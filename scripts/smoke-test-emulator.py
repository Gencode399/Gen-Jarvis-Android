#!/usr/bin/env python3
"""Smoke-test the debug phone APK's local HTTP and WebSocket APIs on a running emulator."""
import base64
import hashlib
import http.client
import json
import os
import socket
import struct
import subprocess
import time
import xml.etree.ElementTree as ET

HOST = "127.0.0.1"
FORWARDED_PORT = 18787
ANDROID_HOST = "127.0.0.1:8787"


def request(method, path, body=None, token=None):
    headers = {"Host": ANDROID_HOST, "Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    payload = None
    if body is not None:
        payload = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    connection = http.client.HTTPConnection(HOST, FORWARDED_PORT, timeout=8)
    connection.request(method, path, body=payload, headers=headers)
    response = connection.getresponse()
    data = response.read()
    status = response.status
    content_type = response.getheader("Content-Type", "")
    connection.close()
    return status, data, content_type


def read_pairing_pin():
    raw = subprocess.check_output(
        ["adb", "exec-out", "run-as", "com.genjarvis.app", "cat", "shared_prefs/jarvis_pairing_v1.xml"],
        timeout=8,
    )
    root = ET.fromstring(raw.decode("utf-8", errors="replace"))
    for item in root.findall("string"):
        if item.attrib.get("name") == "pair_pin" and item.text:
            return item.text
    raise RuntimeError("Phone PIN was not initialized by the app's local panel")


def read_exact(sock, size):
    chunks = bytearray()
    while len(chunks) < size:
        part = sock.recv(size - len(chunks))
        if not part:
            raise RuntimeError("WebSocket closed during frame")
        chunks.extend(part)
    return bytes(chunks)


def read_ws_frame(sock):
    first, second = read_exact(sock, 2)
    opcode = first & 0x0F
    masked = bool(second & 0x80)
    length = second & 0x7F
    if length == 126:
        length = struct.unpack(">H", read_exact(sock, 2))[0]
    elif length == 127:
        length = struct.unpack(">Q", read_exact(sock, 8))[0]
    if length > 65536:
        raise RuntimeError("Unexpected oversized WebSocket message")
    mask = read_exact(sock, 4) if masked else b""
    payload = read_exact(sock, length)
    if masked:
        payload = bytes(value ^ mask[index % 4] for index, value in enumerate(payload))
    return opcode, payload


def write_ws_text(sock, text):
    payload = text.encode()
    mask = os.urandom(4)
    header = bytearray([0x81])
    if len(payload) < 126:
        header.append(0x80 | len(payload))
    elif len(payload) <= 65535:
        header.append(0x80 | 126)
        header.extend(struct.pack(">H", len(payload)))
    else:
        raise ValueError("Smoke message too large")
    header.extend(mask)
    header.extend(value ^ mask[index % 4] for index, value in enumerate(payload))
    sock.sendall(header)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def websocket_smoke(token):
    ws = socket.create_connection((HOST, FORWARDED_PORT), timeout=8)
    ws.settimeout(8)
    key = base64.b64encode(os.urandom(16)).decode()
    protocols = f"jarvis-v1, auth.{token}"
    request_text = (
        "GET /ws HTTP/1.1\r\n"
        f"Host: {ANDROID_HOST}\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        f"Sec-WebSocket-Key: {key}\r\n"
        "Sec-WebSocket-Version: 13\r\n"
        f"Sec-WebSocket-Protocol: {protocols}\r\n\r\n"
    )
    ws.sendall(request_text.encode("ascii"))
    response = bytearray()
    while not response.endswith(b"\r\n\r\n"):
        response.extend(read_exact(ws, 1))
        if len(response) > 8192:
            raise RuntimeError("WebSocket response headers too large")
    headers = response.decode("iso-8859-1")
    if "101 Switching Protocols" not in headers or "Sec-WebSocket-Protocol: jarvis-v1" not in headers:
        raise RuntimeError(f"WebSocket upgrade rejected: {headers.splitlines()[0]}")
    accept = base64.b64encode(hashlib.sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
    if f"Sec-WebSocket-Accept: {accept}" not in headers:
        raise RuntimeError("WebSocket accept hash mismatch")
    op, payload = read_ws_frame(ws)
    if op != 1 or json.loads(payload).get("type") != "status":
        raise RuntimeError("WebSocket initial status frame missing")
    op, payload = read_ws_frame(ws)
    if op != 1 or json.loads(payload).get("type") != "motion":
        raise RuntimeError("WebSocket initial motion frame missing")
    write_ws_text(ws, json.dumps({"type": "ping"}))
    op, payload = read_ws_frame(ws)
    if op != 1 or json.loads(payload).get("type") != "pong":
        raise RuntimeError("WebSocket ping/pong failed")
    return ws


def main():
    deadline = time.time() + 70
    last_error = ""
    while time.time() < deadline:
        try:
            status, body, content_type = request("GET", "/health")
            if status == 200 and json.loads(body).get("ok") is True:
                print("HTTP health check passed.", flush=True)
                break
            last_error = f"health returned HTTP {status}"
        except Exception as exc:  # Android service may still be starting.
            last_error = str(exc)
        time.sleep(2)
    else:
        raise RuntimeError(f"Local HTTP service did not become ready: {last_error}")

    status, html, content_type = request("GET", "/")
    # The brand is split by markup (<b>) in the actual panel; check both visible text fragments.
    require(
        status == 200 and "text/html" in content_type and b"GEN " in html and b"JARVIS" in html,
        f"Home panel was not served as expected: HTTP {status}, content-type={content_type!r}",
    )
    status, body, _ = request("GET", "/api/status")
    require(status == 401, f"Unpaired status endpoint should return HTTP 401, received {status}")

    pin = read_pairing_pin()
    status, body, _ = request("POST", "/api/pair", {"pin": pin, "device": "Arena emulator smoke"})
    paired = json.loads(body)
    require(status == 200 and paired.get("ok") is True, f"PIN pairing failed: HTTP {status}, {body!r}")
    token = paired["token"]
    print("Panel and PIN pairing checks passed.", flush=True)

    status, body, _ = request("GET", "/api/status", token=token)
    state = json.loads(body)
    require(status == 200 and state.get("server", {}).get("running") is True,
            f"Paired status check failed: HTTP {status}, {body!r}")

    ws = websocket_smoke(token)
    status, body, _ = request("POST", "/api/remote/motion", {"x": 0.25, "y": -0.5}, token)
    require(status == 200 and json.loads(body).get("ok") is True,
            f"Motion request failed: HTTP {status}, {body!r}")
    opcode, payload = read_ws_frame(ws)
    motion = json.loads(payload)
    require(opcode == 1 and motion.get("type") == "motion" and motion["motion"]["x"] == 0.25,
            f"WebSocket motion broadcast was incorrect: opcode={opcode}, payload={payload!r}")
    ws.close()
    print("WebSocket ping/pong and motion broadcast checks passed.", flush=True)

    status, body, _ = request("POST", "/api/command", {"text": "not al arena smoke"}, token)
    require(status == 200 and json.loads(body).get("ok") is True,
            f"Offline note command failed: HTTP {status}, {body!r}")
    status, body, _ = request("GET", "/api/notes", token=token)
    notes = json.loads(body).get("notes", [])
    require(status == 200 and any(note.get("text") == "arena smoke" for note in notes),
            f"Note was not persisted locally: HTTP {status}, {body!r}")

    status, body, _ = request("POST", "/api/unpair", {}, token)
    require(status == 200 and json.loads(body).get("ok") is True,
            f"Smoke pairing token could not be revoked: HTTP {status}, {body!r}")
    print("Emulator smoke passed: app launch, HTTP, PIN pairing, status, notes, WebSocket ping/pong and motion broadcast.", flush=True)


if __name__ == "__main__":
    main()
