
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import http.client

PROXY_HOST = "127.0.0.1"
PROXY_PORT = 8889

CONFIG_HOST = "127.0.0.1"
CONFIG_PORT = 8888

WEBHOOK_PATH = "/actuator/webhook"
MAX_BODY_SIZE = 5 * 1024 * 1024


class WebhookProxy(BaseHTTPRequestHandler):

    def do_POST(self):

        if self.path != WEBHOOK_PATH:
            self.send_error(404)
            return

        if self.headers.get("Transfer-Encoding"):
            self.send_error(400)
            return

        lengths = self.headers.get_all("Content-Length", [])

        if len(lengths) != 1:
            self.send_error(411)
            return

        try:
            length = int(lengths[0])
        except ValueError:
            self.send_error(400)
            return

        if length <= 0:
            self.send_error(400)
            return

        if length > MAX_BODY_SIZE:
            self.send_error(413)
            return

        if not self.headers.get("X-Hub-Signature-256"):
            self.send_error(401, "Missing webhook signature")
            return

        connection = None

        try:
            body = self.rfile.read(length)

            if len(body) != length:
                self.send_error(400)
                return

            headers = {
                "Content-Type": self.headers.get(
                    "Content-Type", "application/json"
                )
            }

            for name in (
                "X-Hub-Signature-256",
                "X-GitHub-Event",
                "X-GitHub-Delivery"
            ):
                if self.headers.get(name):
                    headers[name] = self.headers[name]

            connection = http.client.HTTPConnection(
                CONFIG_HOST, CONFIG_PORT, timeout=30
            )

            connection.request(
                "POST",
                WEBHOOK_PATH,
                body=body,
                headers=headers
            )

            response = connection.getresponse()
            response_body = response.read()

            self.send_response(response.status)
            self.send_header(
                "Content-Type",
                response.getheader(
                    "Content-Type", "application/json"
                )
            )
            self.send_header(
                "Content-Length", str(len(response_body))
            )
            self.end_headers()
            self.wfile.write(response_body)

        except (OSError, http.client.HTTPException):
            self.send_error(502, "Config Server unavailable")

        finally:
            if connection:
                connection.close()

    def do_GET(self):
        self.send_error(404)

    do_PUT = do_GET
    do_DELETE = do_GET
    do_PATCH = do_GET
    do_HEAD = do_GET
    do_OPTIONS = do_GET

    def setup(self):
        super().setup()
        self.connection.settimeout(15)

    def log_message(self, format, *args):
        print("[Webhook Proxy]", format % args)


if __name__ == "__main__":
    server = ThreadingHTTPServer(
        (PROXY_HOST, PROXY_PORT),
        WebhookProxy
    )

    print("CitiCore Webhook Proxy started")
    print("Listening on http://127.0.0.1:8889")
    print("Allowed: POST /actuator/webhook")
    print("All other endpoints are blocked")

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        server.server_close()
