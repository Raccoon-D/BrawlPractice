"""PC-side, GPU-only analysis for user-selected training recordings."""

from __future__ import annotations

import json
import os
import re
import shutil
import threading
import uuid
import webbrowser
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse

import cv2
import numpy as np


ROOT = Path(__file__).resolve().parent
JOBS_DIR = ROOT / "jobs"
RESULTS_DIR = ROOT / "results"
PORT = int(os.environ.get("BRAWLPRACTICE_PORT", "8765"))
MAX_UPLOAD_BYTES = 2 * 1024 * 1024 * 1024
PROMPTS = [
    item.strip()
    for item in os.environ.get(
        "BRAWLPRACTICE_PROMPTS", "Brawl Stars cartoon game character"
    ).split(",")
    if item.strip()
]
PALETTE = [(70, 225, 130), (255, 175, 72), (235, 95, 205), (90, 205, 255)]

JOBS: dict[str, dict] = {}
JOBS_LOCK = threading.Lock()
GPU_LOCK = threading.Lock()
EXECUTOR = ThreadPoolExecutor(max_workers=1, thread_name_prefix="gpu-inference")
MODEL = None
DEVICE_NAME = None


PAGE = r"""<!doctype html>
<html lang="uk"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>BrawlPractice • аналіз записів</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#11101b;color:#f3efff;font:16px system-ui,sans-serif}
main{max-width:850px;margin:40px auto;padding:24px}.card{background:#1b1826;border:1px solid #39334b;border-radius:18px;padding:22px;margin:16px 0}
h1{color:#c8b4ff;margin:0 0 8px}p{color:#b8b1c9;line-height:1.5}.muted{font-size:13px}
button{background:#7451bd;color:white;border:0;border-radius:12px;padding:12px 18px;font-size:15px;cursor:pointer}
button:disabled{opacity:.5;cursor:wait}input{display:block;margin:14px 0 18px}progress{width:100%;height:12px}
video{width:100%;max-height:65vh;background:#09080e;border-radius:12px;margin-top:12px}a{color:#cbb7ff}
#state{white-space:pre-wrap;margin-top:12px}.pill{display:inline-block;border-radius:999px;padding:5px 10px;background:#292439;color:#d7c9ff}
</style><main>
<h1>BrawlPractice</h1><p>Вибери тренувальний запис. Файл аналізується на цьому ПК через GPU; телефон лише передає його через USB.</p>
<section class="card"><strong>GPU:</strong> <span id="gpu" class="pill">перевірка…</span>
<p class="muted">Перший запуск може завантажити ваги моделі та текстовий енкодер. Для найкращого результату використовуй запис без обрізаного інтерфейсу гри.</p>
<input id="file" type="file" accept="video/*"><button id="send">Обробити запис</button>
<progress id="progress" max="100" value="0"></progress><div id="state">Очікую відео.</div></section>
<section class="card"><strong>Останній результат</strong><video id="video" controls playsinline></video><p><a id="download" hidden>Завантажити відео з контурами</a></p></section>
<p class="muted">Сегментація експериментальна: модель шукає персонажів за текстовим описом. Точність на різних картах і скінах може відрізнятися. Результат зберігається на ПК без аудіодоріжки.</p>
</main><script>
const $=id=>document.getElementById(id), file=$("file"), send=$("send"), bar=$("progress"), state=$("state");
let current="";
function showResult(id){if(current===id)return;current=id;$("video").src="/api/results/"+id;$("download").href="/api/results/"+id;$("download").download="brawlpractice-"+id+".mp4";$("download").hidden=false}
async function health(){try{let r=await fetch("/api/health"),d=await r.json();$("gpu").textContent=d.gpu?d.device:"GPU NVIDIA не знайдено";$("gpu").style.color=d.gpu?"#8ee3ab":"#ff9eab"}catch{$("gpu").textContent="сервер недоступний"}}
async function monitor(id){for(;;){let r=await fetch("/api/jobs/"+id),d=await r.json();bar.value=d.progress||0;state.textContent=d.message||d.status;if(d.status==="done"){showResult(id);return}if(d.status==="error")return;await new Promise(ok=>setTimeout(ok,1000))}}
send.onclick=async()=>{if(!file.files.length){state.textContent="Спочатку вибери відеозапис.";return}send.disabled=true;bar.value=0;state.textContent="Передавання відео на ПК…";try{
let f=file.files[0],ext=(f.name.split(".").pop()||"mp4").toLowerCase();let r=await fetch("/api/jobs",{method:"POST",headers:{"Content-Type":"application/octet-stream","X-Video-Extension":ext},body:f});
let d=await r.json();if(!r.ok)throw Error(d.error||"Не вдалося передати файл.");bar.value=100;state.textContent="Відео надіслано. GPU обробляє кадри…";await monitor(d.id)
}catch(e){state.textContent=e.message}finally{send.disabled=false}};
async function phoneJobs(){try{let r=await fetch("/api/jobs"),d=await r.json();if(!d.jobs.length)return;let j=d.jobs[0];if(j.status==="uploading"||j.status==="queued"||j.status==="running"){state.textContent=j.message;bar.value=j.progress||0}else if(j.status==="done"){state.textContent=j.message;bar.value=100;showResult(j.id)}else if(j.status==="error"){state.textContent=j.message}}catch{}}
health();phoneJobs();setInterval(phoneJobs,1100);
</script></html>"""


def gpu_status() -> tuple[bool, str]:
    try:
        import torch

        if torch.cuda.is_available():
            return True, torch.cuda.get_device_name(0)
        return False, "CUDA недоступна"
    except Exception as exc:
        return False, f"PyTorch: {exc}"


def get_model():
    global MODEL, DEVICE_NAME
    if MODEL is not None:
        return MODEL
    with GPU_LOCK:
        if MODEL is not None:
            return MODEL
        import torch
        from ultralytics import YOLO, YOLOE

        if not torch.cuda.is_available():
            raise RuntimeError(
                "На ПК не знайдено NVIDIA GPU з доступним CUDA. Перевір PyTorch та драйвер."
            )
        DEVICE_NAME = torch.cuda.get_device_name(0)
        custom_path = os.environ.get("BRAWLPRACTICE_MODEL", "").strip()
        if custom_path:
            model_file = Path(custom_path).expanduser().resolve()
            if not model_file.is_file():
                raise RuntimeError(f"Файл моделі не знайдено: {model_file}")
            MODEL = YOLO(str(model_file))
        else:
            MODEL = YOLOE("yoloe-26s-seg.pt")
            if not PROMPTS:
                raise RuntimeError("Список текстових описів персонажів порожній.")
            MODEL.set_classes(PROMPTS)
        return MODEL


def annotate(frame, prediction):
    masks = getattr(prediction, "masks", None)
    boxes = getattr(prediction, "boxes", None)
    if masks is None or boxes is None:
        return frame
    for index, polygon in enumerate(masks.xy):
        points = np.asarray(polygon, dtype=np.int32)
        if points.ndim != 2 or len(points) < 3:
            continue
        color = PALETTE[index % len(PALETTE)]
        cv2.polylines(frame, [points], True, color, 2, cv2.LINE_AA)
        x, y, width, _ = cv2.boundingRect(points)
        confidence = float(boxes.conf[index].item()) if index < len(boxes) else 0.0
        label = f"CHARACTER {confidence:.0%}"
        top = max(0, y - 25)
        cv2.rectangle(frame, (x, top), (x + max(112, width), top + 23), (21, 16, 35), -1)
        cv2.putText(
            frame, label, (x + 5, top + 16), cv2.FONT_HERSHEY_SIMPLEX, 0.52, color, 1, cv2.LINE_AA
        )
    return frame


def set_job(job_id: str, **values):
    with JOBS_LOCK:
        if job_id in JOBS:
            JOBS[job_id].update(values)


def analyze(job_id: str, input_path: Path, output_path: Path):
    set_job(job_id, status="running", message="Завантаження моделі на GPU…")
    try:
        model = get_model()
        cap = cv2.VideoCapture(str(input_path))
        if not cap.isOpened():
            raise RuntimeError("ПК не зміг відкрити цей відеоформат.")
        frame_count = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
        width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
        height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
        fps = float(cap.get(cv2.CAP_PROP_FPS))
        if width < 2 or height < 2:
            cap.release()
            raise RuntimeError("Відео не містить читабельних кадрів.")
        if width > 7680 or height > 4320:
            cap.release()
            raise RuntimeError("Роздільна здатність понад 8K не підтримується.")
        if not fps or fps < 1 or fps > 240:
            fps = 30.0
        writer = cv2.VideoWriter(
            str(output_path), cv2.VideoWriter_fourcc(*"mp4v"), fps, (width, height)
        )
        if not writer.isOpened():
            cap.release()
            raise RuntimeError("Не вдалося створити відео результату.")

        index = 0
        try:
            while True:
                ok, frame = cap.read()
                if not ok:
                    break
                predictions = model.predict(
                    frame,
                    imgsz=960,
                    conf=0.12,
                    max_det=30,
                    device=0,
                    half=True,
                    verbose=False,
                )
                writer.write(annotate(frame, predictions[0]))
                index += 1
                if index % 8 == 0 or (frame_count > 0 and index >= frame_count):
                    progress = min(99, round(index * 100 / frame_count)) if frame_count > 0 else 0
                    set_job(
                        job_id,
                        progress=progress,
                        message=f"GPU: {DEVICE_NAME or 'CUDA'} · кадр {index}"
                        + (f" / {frame_count}" if frame_count > 0 else ""),
                    )
        finally:
            cap.release()
            writer.release()
        if index == 0 or not output_path.is_file() or output_path.stat().st_size == 0:
            raise RuntimeError("Не вдалося обробити жодного кадру.")
        set_job(
            job_id,
            status="done",
            progress=100,
            message=f"Готово: {index} кадрів · {DEVICE_NAME}",
        )
    except Exception as exc:
        output_path.unlink(missing_ok=True)
        set_job(job_id, status="error", message=str(exc)[:500], error=True)
    finally:
        input_path.unlink(missing_ok=True)
        shutil.rmtree(input_path.parent, ignore_errors=True)


class Handler(BaseHTTPRequestHandler):
    server_version = "BrawlPractice/1.0"

    def log_message(self, fmt, *args):
        print(f"[{self.log_date_time_string()}] {fmt % args}")

    def send_json(self, status: int, value: dict):
        data = json.dumps(value, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        path = urlparse(self.path).path
        if path == "/":
            data = PAGE.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        if path == "/api/health":
            gpu, device = gpu_status()
            return self.send_json(200, {"gpu": gpu, "device": device, "usb_port": PORT})
        if path == "/api/jobs":
            with JOBS_LOCK:
                values = [
                    {"id": key, **value}
                    for key, value in list(JOBS.items())[-10:][::-1]
                ]
            return self.send_json(200, {"jobs": values})
        match = re.fullmatch(r"/api/jobs/([0-9a-f]{32})", path)
        if match:
            job_id = match.group(1)
            with JOBS_LOCK:
                job = JOBS.get(job_id)
                value = dict(job) if job else None
            if value is None:
                return self.send_json(404, {"error": "Завдання не знайдено."})
            return self.send_json(200, {"id": job_id, **value})
        match = re.fullmatch(r"/api/results/([0-9a-f]{32})", path)
        if match:
            return self.send_video(match.group(1))
        self.send_json(404, {"error": "Сторінку не знайдено."})

    def _read_body(self, destination: Path) -> int:
        transferred = self.headers.get("Transfer-Encoding", "").lower()
        total = 0
        with destination.open("wb") as output:
            if "chunked" in transferred:
                while True:
                    line = self.rfile.readline(128)
                    if not line:
                        raise ConnectionError("Передавання відео перервано.")
                    size = int(line.split(b";", 1)[0].strip(), 16)
                    if size == 0:
                        while self.rfile.readline().strip():
                            pass
                        return total
                    remaining = size
                    while remaining:
                        block = self.rfile.read(min(65536, remaining))
                        if not block:
                            raise ConnectionError("Передавання відео перервано.")
                        total += len(block)
                        if total > MAX_UPLOAD_BYTES:
                            raise ValueError("Відеофайл перевищує ліміт 2 ГБ.")
                        output.write(block)
                        remaining -= len(block)
                    if self.rfile.read(2) != b"\r\n":
                        raise ConnectionError("Некоректне передавання відео.")
            length = int(self.headers.get("Content-Length", "0"))
            if length <= 0:
                raise ValueError("Не отримано відеофайл.")
            if length > MAX_UPLOAD_BYTES:
                raise ValueError("Відеофайл перевищує ліміт 2 ГБ.")
            while total < length:
                block = self.rfile.read(min(65536, length - total))
                if not block:
                    raise ConnectionError("Передавання відео перервано.")
                output.write(block)
                total += len(block)
        return total

    def do_POST(self):
        if urlparse(self.path).path != "/api/jobs":
            return self.send_json(404, {"error": "Сторінку не знайдено."})
        gpu, device = gpu_status()
        if not gpu:
            return self.send_json(
                503, {"error": "GPU недоступний. Перевір драйвер NVIDIA та CUDA PyTorch."}
            )
        extension = self.headers.get("X-Video-Extension", "mp4").lower()
        if not re.fullmatch(r"[a-z0-9]{1,8}", extension):
            extension = "mp4"
        job_id = uuid.uuid4().hex
        job_dir = JOBS_DIR / job_id
        job_dir.mkdir(parents=True, exist_ok=False)
        input_path = job_dir / f"input.{extension}"
        output_path = RESULTS_DIR / f"{job_id}.mp4"
        with JOBS_LOCK:
            JOBS[job_id] = {
                "status": "uploading",
                "progress": 0,
                "message": f"Передавання з USB на ПК · {device}",
                "result_url": f"/api/results/{job_id}",
            }
        try:
            size = self._read_body(input_path)
            if size == 0:
                raise ValueError("Отримано порожній файл.")
            RESULTS_DIR.mkdir(parents=True, exist_ok=True)
            set_job(job_id, status="queued", message="Очікує GPU.")
            EXECUTOR.submit(analyze, job_id, input_path, output_path)
            return self.send_json(202, {"id": job_id, "status": "queued"})
        except Exception as exc:
            shutil.rmtree(job_dir, ignore_errors=True)
            set_job(job_id, status="error", message=str(exc)[:500], error=True)
            return self.send_json(400, {"error": str(exc)[:500]})

    def send_video(self, job_id: str):
        path = RESULTS_DIR / f"{job_id}.mp4"
        if not path.is_file():
            return self.send_json(404, {"error": "Відео ще обробляється або не знайдене."})
        size = path.stat().st_size
        start, end, status = 0, size - 1, 200
        header = self.headers.get("Range", "")
        match = re.fullmatch(r"bytes=(\d*)-(\d*)", header)
        if match:
            if match.group(1):
                start = int(match.group(1))
            if match.group(2):
                end = int(match.group(2))
            if start >= size or end < start:
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{size}")
                self.end_headers()
                return
            end = min(end, size - 1)
            status = 206
        length = end - start + 1
        self.send_response(status)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(length))
        if status == 206:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        with path.open("rb") as source:
            source.seek(start)
            remaining = length
            while remaining:
                chunk = source.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)


def main():
    JOBS_DIR.mkdir(parents=True, exist_ok=True)
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    gpu, device = gpu_status()
    print(f"BrawlPractice PC server: http://127.0.0.1:{PORT}")
    print(f"GPU: {device if gpu else 'недоступний — перевір PyTorch/CUDA'}")
    print("Вхідні записи передаються лише через localhost/ADB USB.")
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    if os.environ.get("BRAWLPRACTICE_OPEN_BROWSER") == "1":
        threading.Timer(1.2, lambda: webbrowser.open(f"http://127.0.0.1:{PORT}")).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nСервер зупинено.")
    finally:
        server.server_close()
        EXECUTOR.shutdown(wait=False, cancel_futures=True)


if __name__ == "__main__":
    main()
