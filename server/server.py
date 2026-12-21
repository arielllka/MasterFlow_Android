import argparse
import copy
import csv
import io
from datetime import date
import json
import os
import re
import secrets
import socket
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse


parser = argparse.ArgumentParser(description="Учебный API Master Flow, без сторонних библиотек")
parser.add_argument("--host", default="0.0.0.0")
parser.add_argument("--port", type=int, default=8080)
parser.add_argument("--delay", type=float, default=0.5, help="Задержка ответа в секундах")
parser.add_argument("--scenario", default="ok",
                    choices=["ok", "empty", "401", "404", "409", "429", "500", "timeout", "invalid-json"],
                    help="Ошибка один раз, затем обычные ответы; empty оставляет список пустым")
parser.add_argument("--fail-page", type=int, default=1, help="На какой странице показать ошибку")
parser.add_argument("--storage", type=Path, default=Path(__file__).with_name("runtime-data.json"))
args = parser.parse_args()
data = json.loads((args.storage if args.storage.exists() else Path(__file__).with_name("data.json")).read_text(encoding="utf-8"))
sessions = set()
lock = threading.Lock()
failure_sent = False


def persist(updated):
    global data
    args.storage.parent.mkdir(parents=True, exist_ok=True)
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=args.storage.parent,
                                         prefix=".runtime-data-", delete=False) as output:
            temporary = output.name
            json.dump(updated, output, ensure_ascii=False, indent=2)
            output.flush()
            os.fsync(output.fileno())
        os.replace(temporary, args.storage)
        data = updated
    finally:
        if temporary and os.path.exists(temporary):
            os.unlink(temporary)


def text_field(body, key, maximum, required=False):
    value = body.get(key, "")
    if not isinstance(value, str) or len(value) > maximum or (required and not value.strip()):
        raise ValueError()
    return value.strip()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, format, *values):
        pass

    def send_json(self, status, value, headers=None):
        self.send_bytes(status, json.dumps(value, ensure_ascii=False).encode("utf-8"), headers)

    def send_bytes(self, status, body, headers=None, content_type="application/json; charset=utf-8"):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.close_connection = True
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass

    def do_POST(self):
        path = urlparse(self.path).path
        if path == "/api/session":
            token = secrets.token_urlsafe(32)
            with lock:
                sessions.add(token)
            return self.send_json(200, {"token": token})
        authorization = self.headers.get("Authorization", "")
        with lock:
            authorized = authorization.startswith("Bearer ") and authorization[7:] in sessions
        if not authorized:
            return self.send_json(401, {"code": "session_expired"})
        if path not in ("/api/clients", "/api/appointments"):
            return self.send_json(404, {"code": "not_found"})
        request_id = self.headers.get("Idempotency-Key", "")
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 16384 or not re.fullmatch(r"[a-zA-Z0-9-]{16,128}", request_id):
                raise ValueError()
            body = json.loads(self.rfile.read(length))
            if not isinstance(body, dict):
                raise ValueError()
            time.sleep(max(0, args.delay))
            with lock:
                previous = data.get("requests", {}).get(request_id)
                if previous:
                    if previous["path"] != path or previous["body"] != body:
                        return self.send_json(409, {"code": "request_changed"})
                    return self.send_json(200, previous["response"])
                updated = copy.deepcopy(data)
                if path == "/api/clients":
                    name = text_field(body, "name", 100, required=True)
                    phone = text_field(body, "phone", 30)
                    email = text_field(body, "email", 254)
                    notes = text_field(body, "notes", 2000)
                    if phone and not 7 <= sum(character.isdigit() for character in phone) <= 15:
                        raise ValueError()
                    if email and not re.fullmatch(r"[^\s@]+@[^\s@]+\.[^\s@]+", email):
                        raise ValueError()
                    response = {"id": max((item["id"] for item in updated["clients"]), default=0) + 1,
                                "name": name, "phone": phone, "email": email, "notes": notes}
                    updated["clients"].append(response)
                else:
                    client_id, duration, price = body.get("clientId"), body.get("durationMinutes"), body.get("price")
                    if any(type(value) is not int for value in (client_id, duration, price)):
                        raise ValueError()
                    start_time = text_field(body, "startTime", 5, required=True)
                    service_name = text_field(body, "serviceName", 100, required=True)
                    if not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", start_time) or not 1 <= duration <= 1440 or price < 0:
                        raise ValueError()
                    hour, minute = map(int, start_time.split(":"))
                    start = hour * 60 + minute
                    if start + duration > 1440:
                        raise ValueError()
                    client = next((item for item in updated["clients"] if item["id"] == client_id), None)
                    if client is None:
                        return self.send_json(404, {"code": "client_not_found"})
                    for item in updated["appointments"]:
                        other_hour, other_minute = map(int, item["startTime"].split(":"))
                        other_start = other_hour * 60 + other_minute
                        if start < other_start + item["durationMinutes"] and other_start < start + duration:
                            return self.send_json(409, {"code": "schedule_conflict"})
                    service = next((item for item in updated["services"] if item["name"].casefold() == service_name.casefold()), None)
                    if service is None:
                        service = {"id": max((item["id"] for item in updated["services"]), default=0) + 1, "name": service_name}
                        updated["services"].append(service)
                    response = {"id": max((item["id"] for item in updated["appointments"]), default=0) + 1,
                                "clientId": client_id, "clientName": client["name"],
                                "serviceId": service["id"], "serviceName": service["name"],
                                "startTime": start_time, "durationMinutes": duration, "price": price}
                    updated["appointments"].append(response)
                updated.setdefault("requests", {})[request_id] = {"path": path, "body": body, "response": response}
                persist(updated)
            self.send_json(201, response)
        except (ValueError, UnicodeDecodeError):
            self.send_json(400, {"code": "invalid_request"})
        except OSError:
            self.send_json(500, {"code": "storage_error"})

    def do_GET(self):
        global failure_sent
        if urlparse(self.path).path == "/api/health":
            return self.send_json(200, {"service": "masterflow"})
        authorization = self.headers.get("Authorization", "")
        with lock:
            authorized = authorization.startswith("Bearer ") and authorization[7:] in sessions
        if not authorized:
            return self.send_json(401, {"code": "session_expired"})
        with lock:
            snapshot = copy.deepcopy(data)
        url = urlparse(self.path)
        time.sleep(max(0, args.delay))
        records = sorted(snapshot["appointments"], key=lambda item: (item["startTime"], item["id"]))
        if args.scenario == "empty":
            records = []
        if url.path == "/api/services":
            return self.send_json(200, snapshot["services"])
        if url.path == "/api/clients":
            return self.send_json(200, snapshot["clients"])
        if url.path == "/api/appointments/export":
            output = io.StringIO(newline="")
            writer = csv.writer(output)
            writer.writerow(["Время", "Клиент", "Услуга", "Длительность, мин", "Стоимость"])
            for record in records:
                row = [record["startTime"], record["clientName"], record["serviceName"], record["durationMinutes"], record["price"]]
                writer.writerow(["'" + value if isinstance(value, str) and value.startswith(("=", "+", "-", "@", "\t", "\r")) else value for value in row])
            return self.send_bytes(200, output.getvalue().encode("utf-8-sig"),
                                   {"Content-Disposition": f'attachment; filename="schedule-{date.today().isoformat()}.csv"'}, content_type="text/csv; charset=utf-8")
        if url.path.startswith("/api/appointments/"):
            try:
                record_id = int(url.path.rsplit("/", 1)[1])
            except ValueError:
                return self.send_json(400, {"code": "invalid_id"})
            record = next((item for item in records if item["id"] == record_id), None)
            return self.send_json(200, record) if record else self.send_json(404, {"code": "not_found"})
        if url.path != "/api/appointments":
            return self.send_json(404, {"code": "not_found"})
        query = parse_qs(url.query)
        try:
            offset = int(query.get("cursor", ["0"])[0])
            limit = int(query.get("limit", ["3"])[0])
            service_id = int(query.get("serviceId", ["0"])[0])
            if offset < 0 or not 1 <= limit <= 100:
                raise ValueError()
        except ValueError:
            return self.send_json(400, {"code": "invalid_query"})
        with lock:
            fail = (not failure_sent and args.scenario not in ("ok", "empty")
                    and offset // limit + 1 == args.fail_page)
            if fail:
                failure_sent = True
        if fail:
            if args.scenario == "invalid-json":
                return self.send_bytes(200, b'{"items":')
            if args.scenario == "timeout":
                time.sleep(12)
            else:
                return self.send_json(int(args.scenario), {"code": "schedule_changed"},
                                      {"Retry-After": "3"} if args.scenario == "429" else None)
        name = query.get("q", [""])[0].strip().casefold()
        service = next((item["name"] for item in snapshot["services"] if item["id"] == service_id), None)
        matching = [item for item in records if name in item["clientName"].casefold()
                    and (service_id == 0 or item["serviceName"] == service)]
        end = offset + limit
        self.send_json(200, {
            "items": matching[offset:end],
            "nextCursor": str(end) if end < len(matching) else None,
            "dayCount": len(records),
            "dayRevenue": sum(item["price"] for item in records),
            "nextAppointment": records[0] if records else None,
            "dayPreview": records[:3],
        })


if __name__ == "__main__":
    if ":" in args.host:
        class DualStackServer(ThreadingHTTPServer):
            address_family = socket.AF_INET6

            def server_bind(self):
                self.socket.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 0)
                super().server_bind()

        server = DualStackServer((args.host, args.port), Handler)
    else:
        server = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"Master Flow API: http://{args.host}:{args.port}/api/", flush=True)
    print("Остановка: Ctrl+C", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
