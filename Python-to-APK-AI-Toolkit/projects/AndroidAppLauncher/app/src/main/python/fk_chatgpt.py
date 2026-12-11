"""User-authorized ChatGPT plan access for FK. Credentials stay in process memory."""
import base64
import hashlib
import json
import os
import secrets
import tempfile
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlencode, urlsplit

import jwt
import requests

ISSUER = "https://auth.openai.com"
API = "https://api.openai.com/v1"
SCOPE = "chatgpt.tokens.use.direct"
_session = {}
_lock = threading.Lock()


def save_registration(path, data):
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, delete=False) as out:
        temp = Path(out.name)
        json.dump(data, out)
    try:
        os.replace(temp, path)
    finally:
        temp.unlink(missing_ok=True)


def sign_in(directory, open_url):
    """Open the system browser and accept only the callback for this attempt."""
    if not _lock.acquire(blocking=False):
        raise RuntimeError("FK is already connecting")
    try:
        path = Path(directory) / "fk-registration.json"
        saved = json.loads(path.read_text()) if path.exists() else {"host": uuid.uuid4().urn}
        save_registration(path, saved)
        state, nonce, verifier = (secrets.token_urlsafe(48) for _ in range(3))
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
        result = {}

        class Callback(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                parts = urlsplit(self.path)
                query = parse_qs(parts.query, max_num_fields=20)
                if (parts.path != "/auth/callback" or self.headers.get("Host") != address
                        or not secrets.compare_digest(query.get("state", [""])[0], state)):
                    self.send_error(400)
                    return
                result.update({k: v[0] for k, v in query.items() if len(v) == 1})
                self.send_response(200)
                self.send_header("Content-Type", "text/plain; charset=utf-8")
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(b"Return to FK to finish connecting.")

        class Listener(HTTPServer):
            def get_request(self):
                connection, peer = super().get_request()
                connection.settimeout(3)
                return connection, peer

        with Listener(("127.0.0.1", 0), Callback) as server:
            server.timeout = 1
            address = f"127.0.0.1:{server.server_port}"
            redirect = f"http://{address}/auth/callback"
            params = dict(client_id=saved.get("client", "dynamic_agent_client"), ext_agent_host_id=saved["host"],
                          response_type="code", redirect_uri=redirect, resource=API, state=state, nonce=nonce,
                          scope="openid profile email offline_access resource.invoke " + SCOPE,
                          code_challenge_method="S256", code_challenge=challenge)
            if "client" not in saved:
                params["agent_name_hint"] = "DedSec FK Assistant"
            open_url(ISSUER + "/api/accounts/authorize?" + urlencode(params))
            deadline = time.monotonic() + 180
            while not result and time.monotonic() < deadline:
                server.handle_request()
        if "error" in result or not result.get("code"):
            raise RuntimeError("Sign-in was declined or expired")
        client = result.get("client_id", saved.get("client"))
        if not client or client == "dynamic_agent_client" or saved.get("client", client) != client:
            raise RuntimeError("Invalid app registration")
        response = requests.post(ISSUER + "/api/accounts/oauth/token", data=dict(grant_type="authorization_code",
                                 client_id=client, code=result["code"], code_verifier=verifier, redirect_uri=redirect,
                                 resource=API), timeout=30, allow_redirects=False)
        response.raise_for_status()
        tokens = response.json()
        identity = tokens["id_token"]
        jwks = jwt.PyJWKClient(ISSUER + "/.well-known/jwks.json")
        key = jwks.get_signing_key_from_jwt(identity).key
        claims = jwt.decode(identity, key, algorithms=["RS256"], issuer=ISSUER, audience=client,
                            options={"require": ["exp", "iss", "aud", "sub", "nonce"]})
        if claims["nonce"] != nonce or saved.get("sub", claims["sub"]) != claims["sub"]:
            raise RuntimeError("Account validation failed")
        if SCOPE not in tokens.get("scope", "").split():
            raise RuntimeError("ChatGPT plan usage permission was not granted")
        save_registration(path, {"host": saved["host"], "client": client, "sub": claims["sub"]})
        _session.update(token=tokens["access_token"], expires=time.monotonic()+int(tokens["expires_in"]))
        return claims.get("email", "Connected")
    finally:
        _lock.release()


def android_sign_in(directory, browser):
    return sign_in(directory, browser.openUrl)


def disconnect(directory):
    with _lock:
        _session.clear()
        path = Path(directory) / "fk-registration.json"
        if path.is_file():
            save_registration(path, {"host": json.loads(path.read_text())["host"]})


def headers():
    if time.monotonic() >= _session.get("expires", 0):
        raise RuntimeError("Sign in to ChatGPT to continue")
    return {"Authorization": "Bearer " + _session["token"]}


def models():
    response = requests.get(API + "/models", headers=headers(), timeout=30, allow_redirects=False)
    response.raise_for_status()
    return [m["slug"] for m in response.json()["models"] if m.get("visibility") == "list"]


def ask(model, prompt, mode, image_file=None, history_json="[]"):
    if not prompt.strip():
        raise ValueError("Enter a question first")
    instructions = {"everyday": "Answer clearly and concisely.", "work": "Give a careful, structured answer.",
                    "script": "Write readable code and explain its inputs and outputs.",
                    "image": "Generate an image using the image generation tool."}
    history = json.loads(history_json)[-8:]
    turns = [{"role": "assistant" if i % 2 else "user", "content": value[:12000]} for i, value in enumerate(history)]
    turns.append({"role":"user", "content":prompt})
    body = {"model": model, "input": turns, "instructions": instructions[mode], "store": False, "stream": True}
    if mode == "image":
        if not image_file:
            raise ValueError("Choose where to save the image")
        body["tools"] = [{"type": "image_generation"}]
    text, image, completed = [], None, False
    with requests.post(API + "/responses", headers=headers(), json=body, timeout=(15, 180),
                       allow_redirects=False, stream=True) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if not line.startswith(b"data:") or line[5:].strip() == b"[DONE]":
                continue
            event = json.loads(line[5:])
            kind = event.get("type")
            if kind == "response.output_text.delta":
                text.append(event["delta"])
            elif kind == "response.output_item.done":
                item = event.get("item", {})
                if item.get("type") == "image_generation_call":
                    image = item.get("result")
            elif kind == "response.completed":
                completed = True
            elif kind in ("error", "response.failed", "response.incomplete"):
                raise RuntimeError("ChatGPT could not complete this request")
    if not completed:
        raise RuntimeError("ChatGPT response was interrupted")
    if mode == "image":
        if not image:
            raise RuntimeError("This model did not return an image")
        data = base64.b64decode(image, validate=True)
        if not data.startswith(b"\x89PNG\r\n\x1a\n"):
            raise ValueError("Unexpected image format")
        with open(image_file, "xb") as out:
            out.write(data)
        return str(image_file)
    return "".join(text)
