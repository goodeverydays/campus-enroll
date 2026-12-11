"""Opt-in loopback simulator for the existing academic SSO protocol."""
import argparse
import html
import hmac
import json
import os
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

STUDENT = {
    "studentNo": "QA-SSO-001", "name": "合成教务学生",
    "departmentCode": "QA-SSO", "departmentName": "合成院系",
    "majorCode": "QA-SSO", "majorName": "合成专业", "gradeYear": 2026, "status": "ACTIVE",
}


def loopback_origin(value):
    url = urllib.parse.urlsplit(value)
    if (url.scheme != "http" or url.hostname != "127.0.0.1" or not url.port
            or url.netloc != f"127.0.0.1:{url.port}" or url.path or url.query or url.fragment):
        raise ValueError("Expected http://127.0.0.1:<port>")
    return value


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, fp, code, message, headers, newurl):
        return None


def run():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--qa", action="store_true", required=True)
    parser.add_argument("--port", type=int, required=True)
    for name in ("student", "auth", "frontend"):
        parser.add_argument(f"--{name}", required=True, type=loopback_origin)
    args = parser.parse_args()
    key = os.environ["LEGACY_SYSTEM_API_KEY"]
    password = os.environ["QA_ACADEMIC_PASSWORD"].encode()
    if len(key.encode()) < 24 or len(password) < 24:
        parser.error("QA credentials must be generated separately and contain at least 24 bytes")
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())

    def backend(url, method, body, headers=None):
        request = urllib.request.Request(url, json.dumps(body).encode(), method=method,
                                        headers={"Content-Type": "application/json", **(headers or {})})
        with opener.open(request, timeout=3) as response:
            result = json.load(response)
        if result["code"] != 0:
            raise ValueError("Backend returned business error")
        return result["data"]

    class Portal(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def reply(self, status, message=""):
            body = ("""<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<title>模拟教务</title><h1>模拟教务</h1>
<form method="post"><label>学号 <input name="studentNo" required></label>
<label>演练密码 <input name="password" type="password" required></label>
<button>登录并进入选课</button></form>"""
                    + (f'<p role="alert">{html.escape(message)}</p>' if message else "")).encode()
            self.send_response(status)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            self.reply(200 if self.path == "/" else 404)

        def do_POST(self):
            if self.path != "/":
                return self.reply(404)
            try:
                size = int(self.headers.get("Content-Length", "0"))
                if not 0 < size <= 2048:
                    return self.reply(400, "无法读取登录请求")
                form = urllib.parse.parse_qs(self.rfile.read(size).decode())
            except (ValueError, UnicodeError):
                return self.reply(400, "无法读取登录请求")
            if (form.get("studentNo") != [STUDENT["studentNo"]]
                    or not hmac.compare_digest(form.get("password", [""])[0].encode(), password)):
                return self.reply(401, "学号或演练密码无效")
            try:
                student = backend(args.student + "/internal/v1/students/legacy/qa-student-001", "PUT", STUDENT)
                ticket = backend(args.auth + "/internal/v1/auth/sso-tickets", "POST",
                                 {"legacySystem": "qa-academic", "legacyUserId": "qa-student-001",
                                  "studentId": student["student"]["id"]},
                                 {"X-Legacy-System-Key": key})["ticket"]
            except (OSError, ValueError, KeyError):
                return self.reply(503, "暂时无法进入选课，请稍后重试")
            self.send_response(303)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("Location", args.frontend + "/sso?" + urllib.parse.urlencode({"ticket": ticket}))
            self.end_headers()

    ThreadingHTTPServer(("127.0.0.1", args.port), Portal).serve_forever()


if __name__ == "__main__":
    run()
