#!/usr/bin/env python3
"""HTTP API for viewing and continuing local Codex and Claude Code sessions through Tailscale Serve."""

from __future__ import annotations

import argparse
import base64
import binascii
import json
import re
import shutil
import subprocess
import tempfile
import threading
import time
import uuid
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

SESSION_ID = re.compile(r"^[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$")
REMOTE_SESSION_ID = re.compile(r"^(?:claude-)?[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$")
ENVIRONMENT_CONTEXT = re.compile(r"^<environment_context(?:\s[^>]*)?>.*?</environment_context>\s*", re.DOTALL)
MAX_SESSIONS = 250
MAX_MESSAGES = 120
MAX_MESSAGE_LENGTH = 8000
MAX_SEARCH_HITS = 150
MAX_PROMPT_LENGTH = 24000
MAX_ATTACHMENT_BYTES = 12 * 1024 * 1024
MAX_REQUEST_BYTES = 18 * 1024 * 1024
MAX_ATTACHMENTS = 8
JOB_TIMEOUT_SECONDS = 1800
JOBS: dict[str, dict] = {}
ACTIVE_SESSIONS: set[str] = set()
JOBS_LOCK = threading.Lock()


def sessions_root() -> Path:
    return Path.home() / ".codex" / "sessions"


def claude_sessions_root() -> Path:
    return Path.home() / ".claude" / "projects"


def safe_session_files(root: Path) -> list[tuple[Path, float]]:
    try:
        base = root.resolve(strict=True)
    except OSError:
        return []
    files: list[tuple[Path, float]] = []
    try:
        for path in base.rglob("*.jsonl"):
            try:
                resolved = path.resolve(strict=True)
                resolved.relative_to(base)
                if resolved.is_file():
                    files.append((resolved, resolved.stat().st_mtime))
            except (OSError, ValueError):
                continue
    except OSError:
        return []
    files.sort(key=lambda item: item[1], reverse=True)
    return files


def read_metadata(path: Path) -> dict | None:
    try:
        with path.open("r", encoding="utf-8") as stream:
            first = json.loads(stream.readline())
        if not isinstance(first, dict):
            return None
        if first.get("type") != "session_meta":
            return None
        payload = first.get("payload") or {}
        session_id = payload.get("id", "")
        cwd = payload.get("cwd", "")
        if not isinstance(session_id, str) or not SESSION_ID.fullmatch(session_id) or not isinstance(cwd, str):
            return None
        return {"id": session_id, "cwd": cwd}
    except (OSError, ValueError, TypeError):
        return None


def read_claude_metadata(path: Path) -> dict | None:
    try:
        with path.open("r", encoding="utf-8") as stream:
            for _ in range(32):
                line = stream.readline()
                if not line:
                    break
                try:
                    row = json.loads(line)
                except ValueError:
                    continue
                if not isinstance(row, dict):
                    continue
                if row.get("type") not in ("user", "assistant"):
                    continue
                message = row.get("message") or {}
                if not isinstance(message, dict):
                    message = {}
                session_id = row.get("sessionId") or message.get("sessionId") or path.stem
                cwd = row.get("cwd") or message.get("cwd")
                if isinstance(session_id, str) and SESSION_ID.fullmatch(session_id) and isinstance(cwd, str):
                    return {"id": f"claude-{session_id}", "cwd": cwd}
    except (OSError, TypeError):
        return None
    return None


def message_text(payload: dict) -> str:
    content = payload.get("content")
    if not isinstance(content, list):
        return ""
    parts = []
    for item in content:
        if isinstance(item, dict) and isinstance(item.get("text"), str):
            parts.append(item["text"])
    return "".join(parts)


def clean_text(text: str, is_user: bool) -> str:
    value = text.strip()
    if is_user:
        value = ENVIRONMENT_CONTEXT.sub("", value).strip()
    if len(value) > MAX_MESSAGE_LENGTH:
        value = value[:MAX_MESSAGE_LENGTH] + "…"
    return value


def claude_message_text(row: dict) -> str:
    message = row.get("message") or {}
    if not isinstance(message, dict):
        return ""
    if isinstance(message.get("content"), str):
        return message["content"]
    return message_text(message)


def read_messages(path: Path, provider: str = "Codex") -> list[dict]:
    events: deque[dict] = deque(maxlen=MAX_MESSAGES)
    responses: deque[dict] = deque(maxlen=MAX_MESSAGES)
    try:
        with path.open("r", encoding="utf-8") as stream:
            for line in stream:
                try:
                    row = json.loads(line)
                except (ValueError, TypeError):
                    continue
                if not isinstance(row, dict):
                    continue
                if provider == "Claude Code":
                    row_type = row.get("type")
                    if row_type not in ("user", "assistant"):
                        continue
                    user = row_type == "user"
                    text = clean_text(claude_message_text(row), user)
                    if text:
                        events.append({"user": user, "text": text})
                    continue
                payload = row.get("payload") or {}
                if not isinstance(payload, dict):
                    continue
                row_type = row.get("type")
                item_type = payload.get("type")
                if row_type == "event_msg" and item_type in ("user_message", "agent_message"):
                    user = item_type == "user_message"
                    text = clean_text(payload.get("message", "") if isinstance(payload.get("message"), str) else "", user)
                    if text:
                        events.append({"user": user, "text": text})
                elif row_type == "response_item" and item_type == "message":
                    role = payload.get("role")
                    if role in ("user", "assistant"):
                        user = role == "user"
                        text = clean_text(message_text(payload), user)
                        if text:
                            responses.append({"user": user, "text": text})
    except OSError:
        return []
    return list(events or responses)


def read_title(path: Path, provider: str = "Codex") -> str:
    try:
        with path.open("r", encoding="utf-8") as stream:
            for line in stream:
                try:
                    row = json.loads(line)
                except (ValueError, TypeError):
                    continue
                if not isinstance(row, dict):
                    continue
                if provider == "Claude Code":
                    if row.get("type") != "user":
                        continue
                    title = clean_text(claude_message_text(row), True).replace("\n", " ")
                    if title:
                        return title
                    continue
                payload = row.get("payload") or {}
                if not isinstance(payload, dict):
                    continue
                is_user_event = row.get("type") == "event_msg" and payload.get("type") == "user_message"
                is_user_response = row.get("type") == "response_item" and payload.get("type") == "message" \
                    and payload.get("role") == "user"
                if is_user_event or is_user_response:
                    raw = payload.get("message", "") if is_user_event else message_text(payload)
                    if isinstance(raw, str):
                        title = clean_text(raw, True).replace("\n", " ")
                        if title:
                            return title
    except OSError:
        pass
    return "Untitled chat"


def session_index() -> dict[str, tuple[dict, Path]]:
    found: list[tuple[float, str, dict]] = []
    for provider, root, metadata_reader in (
        ("Codex", sessions_root(), read_metadata),
        ("Claude Code", claude_sessions_root(), read_claude_metadata),
    ):
        for path, modified in safe_session_files(root):
            metadata = metadata_reader(path)
            if metadata is None:
                continue
            found.append((modified, provider, {**metadata, "file": path}))
    found.sort(key=lambda item: item[0], reverse=True)
    index: dict[str, tuple[dict, Path]] = {}
    for modified, provider, metadata in found:
        if metadata["id"] in index:
            continue
        path = metadata["file"]
        try:
            project = Path(metadata["cwd"]).name or metadata["cwd"]
        except (OSError, ValueError):
            project = "Project"
        index[metadata["id"]] = ({
            "id": metadata["id"],
            "project": project,
            "updated": int(modified * 1000),
            "provider": provider,
        }, path)
        if len(index) >= MAX_SESSIONS:
            break
    return index


def session_list() -> dict:
    items = []
    for summary, path in session_index().values():
        title = read_title(path, summary["provider"]).strip() or "Untitled chat"
        summary["title"] = title[:72] + ("…" if len(title) > 72 else "")
        items.append(summary)
    return {"sessions": items}


def session_search(query: str) -> dict:
    needle = query.casefold()
    hits = []
    for summary, path in session_index().values():
        title = read_title(path, summary["provider"]).strip() or "Untitled chat"
        title = title[:72] + ("…" if len(title) > 72 else "")
        match = None
        for message_index, message in enumerate(read_messages(path, summary["provider"])):
            text = message["text"]
            start = text.casefold().find(needle)
            if start >= 0:
                left = max(0, start - 70)
                right = min(len(text), start + len(query) + 110)
                match = {
                    "snippet": ("…" if left else "") + text[left:right] + ("…" if right < len(text) else ""),
                    "message": message_index,
                }
                break
        if match is None and needle in title.casefold():
            match = {"snippet": title, "message": -1}
        if match is None and needle in summary["project"].casefold():
            match = {"snippet": summary["project"], "message": -1}
        if match is not None:
            hits.append({**summary, "title": title, **match})
            if len(hits) >= MAX_SEARCH_HITS:
                break
    return {"hits": hits}


def start_session_turn(session_id: str, summary: dict, path: Path, prompt: str,
                       attachments: list[tuple[str, bytes]]) -> str:
    provider = summary["provider"]
    actual_id = session_id.removeprefix("claude-")
    cwd = Path(summary.get("cwd") or Path.home()).expanduser()
    if not cwd.is_dir():
        cwd = Path.home()
    if provider == "Codex":
        executable = shutil.which("codex")
        if not executable:
            raise RuntimeError("Codex CLI is not available in the PC session server PATH.")
    elif provider == "Claude Code":
        executable = shutil.which("claude")
        if not executable:
            raise RuntimeError("Claude Code CLI is not available in the PC session server PATH.")
    else:
        raise ValueError("Sending is not supported for this provider.")

    job_id = uuid.uuid4().hex
    with JOBS_LOCK:
        if session_id in ACTIVE_SESSIONS:
            raise RuntimeError("This session already has an active request.")
        cutoff = time.time() - 12 * 60 * 60
        for old_id in [key for key, job in JOBS.items() if job.get("updated", 0) < cutoff]:
            JOBS.pop(old_id, None)
        JOBS[job_id] = {"id": job_id, "status": "running", "updated": time.time()}
        ACTIVE_SESSIONS.add(session_id)

    attachment_dir = ""
    prompt_text = prompt
    try:
        if attachments:
            attachment_dir = tempfile.mkdtemp(prefix="pocket-agents-attachments-")
            paths = []
            for index, (name, data) in enumerate(attachments, start=1):
                safe_name = re.sub(r"[^A-Za-z0-9._-]+", "_", Path(name).name).strip(".")[:80] or "attachment"
                destination = Path(attachment_dir) / f"{index:02d}-{safe_name}"
                destination.write_bytes(data)
                paths.append(str(destination))
            prompt_text += "\n\nAttached files to inspect:\n" + "\n".join(f"- {item}" for item in paths)
    except Exception:
        with JOBS_LOCK:
            ACTIVE_SESSIONS.discard(session_id)
            JOBS.pop(job_id, None)
        if attachment_dir:
            shutil.rmtree(attachment_dir, ignore_errors=True)
        raise

    if provider == "Codex":
        command = [executable, "exec", "resume", "--json", "--full-auto"]
        if attachment_dir:
            command += ["--add-dir", attachment_dir]
        command += [actual_id, prompt_text]
    elif provider == "Claude Code":
        command = [executable, "--resume", actual_id, "--print", "--permission-mode", "acceptEdits"]
        if attachment_dir:
            command += ["--add-dir", attachment_dir]
        command.append(prompt_text)

    def run() -> None:
        result = {"id": job_id, "status": "done", "updated": time.time()}
        try:
            with tempfile.TemporaryFile(mode="w+t", encoding="utf-8") as output, \
                 tempfile.TemporaryFile(mode="w+t", encoding="utf-8") as errors:
                process = subprocess.Popen(command, cwd=str(cwd), stdin=subprocess.DEVNULL,
                    stdout=output, stderr=errors, text=True, start_new_session=True)
                try:
                    code = process.wait(timeout=JOB_TIMEOUT_SECONDS)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
                    raise RuntimeError("The agent request timed out.")
                if code != 0:
                    errors.seek(max(0, errors.tell() - 2400))
                    message = errors.read().strip()
                    result = {"id": job_id, "status": "failed", "error": message[-2000:] or "The agent exited with an error.", "updated": time.time()}
        except Exception as error:
            result = {"id": job_id, "status": "failed", "error": str(error)[:2000], "updated": time.time()}
        finally:
            if attachment_dir:
                shutil.rmtree(attachment_dir, ignore_errors=True)
            with JOBS_LOCK:
                JOBS[job_id] = result
                ACTIVE_SESSIONS.discard(session_id)

    threading.Thread(target=run, name=f"pc-session-{job_id[:8]}", daemon=True).start()
    return job_id


class Handler(BaseHTTPRequestHandler):
    server_version = "PocketAgentsSessions/1"

    def send_json(self, status: int, value: dict) -> None:
        body = json.dumps(value, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:
        if not self.headers.get("Tailscale-User-Login"):
            self.send_json(403, {"error": "Use the Tailscale Serve address"})
            return
        route = urlsplit(self.path).path.rstrip("/") or "/"
        if route == "/api/health":
            self.send_json(200, {"ok": True, "version": 1})
            return
        if route == "/api/sessions":
            self.send_json(200, session_list())
            return
        if route == "/api/search":
            query = parse_qs(urlsplit(self.path).query).get("q", [""])[0].strip()
            if not query:
                self.send_json(400, {"error": "Search query is required"})
                return
            self.send_json(200, session_search(query[:128]))
            return
        job_prefix = "/api/jobs/"
        if route.startswith(job_prefix):
            job_id = route[len(job_prefix):]
            if not re.fullmatch(r"[0-9a-f]{32}", job_id):
                self.send_json(400, {"error": "Invalid job id"})
                return
            with JOBS_LOCK:
                job = JOBS.get(job_id)
            if job is None:
                self.send_json(404, {"error": "Job not found"})
            else:
                self.send_json(200, job)
            return
        prefix = "/api/sessions/"
        if route.startswith(prefix):
            session_id = route[len(prefix):]
            if not REMOTE_SESSION_ID.fullmatch(session_id):
                self.send_json(400, {"error": "Invalid session id"})
                return
            session = session_index().get(session_id)
            if session is None:
                self.send_json(404, {"error": "Session not found"})
                return
            summary, path = session
            self.send_json(200, {**summary, "title": read_title(path, summary["provider"]),
                "messages": read_messages(path, summary["provider"])})
            return
        self.send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        if not self.headers.get("Tailscale-User-Login"):
            self.send_json(403, {"error": "Use the Tailscale Serve address"})
            return
        route = urlsplit(self.path).path.rstrip("/")
        prefix = "/api/sessions/"
        suffix = "/messages"
        if not route.startswith(prefix) or not route.endswith(suffix):
            self.send_json(404, {"error": "Not found"})
            return
        session_id = route[len(prefix):-len(suffix)]
        if not REMOTE_SESSION_ID.fullmatch(session_id):
            self.send_json(400, {"error": "Invalid session id"})
            return
        try:
            size = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            size = 0
        if size <= 0 or size > MAX_REQUEST_BYTES:
            self.send_json(413, {"error": "Message is empty or too large"})
            return
        try:
            body = json.loads(self.rfile.read(size))
        except (ValueError, UnicodeDecodeError):
            self.send_json(400, {"error": "Invalid JSON"})
            return
        prompt = body.get("text", "") if isinstance(body, dict) else ""
        raw_attachments = body.get("attachments", []) if isinstance(body, dict) else []
        if not isinstance(prompt, str) or not isinstance(raw_attachments, list):
            self.send_json(400, {"error": "Invalid message"})
            return
        if len(raw_attachments) > MAX_ATTACHMENTS:
            self.send_json(413, {"error": "Too many attachments"})
            return
        attachments: list[tuple[str, bytes]] = []
        total_attachment_bytes = 0
        try:
            for item in raw_attachments:
                if not isinstance(item, dict):
                    raise ValueError("Invalid attachment")
                name = item.get("name", "attachment")
                encoded = item.get("data", "")
                if not isinstance(name, str) or not isinstance(encoded, str) or len(encoded) > MAX_ATTACHMENT_BYTES * 4 // 3 + 8:
                    raise ValueError("Invalid attachment")
                data = base64.b64decode(encoded, validate=True)
                if not data:
                    raise ValueError("Empty attachment")
                total_attachment_bytes += len(data)
                if total_attachment_bytes > MAX_ATTACHMENT_BYTES:
                    raise ValueError("Attachments exceed 12 MiB")
                attachments.append((name[:160], data))
        except (ValueError, binascii.Error) as error:
            self.send_json(400, {"error": str(error) or "Invalid attachment"})
            return
        prompt = prompt.strip()
        if not prompt and not attachments:
            self.send_json(400, {"error": "Message or attachment is required"})
            return
        if len(prompt) > MAX_PROMPT_LENGTH:
            self.send_json(413, {"error": "Message is too long"})
            return
        session = session_index().get(session_id)
        if session is None:
            self.send_json(404, {"error": "Session not found"})
            return
        summary, path = session
        metadata = read_metadata(path) if summary["provider"] == "Codex" else read_claude_metadata(path)
        if metadata is None:
            self.send_json(404, {"error": "Session metadata is unavailable"})
            return
        summary["cwd"] = metadata.get("cwd", "")
        try:
            job_id = start_session_turn(session_id, summary, path, prompt, attachments)
        except RuntimeError as error:
            self.send_json(409, {"error": str(error)})
            return
        except (ValueError, OSError) as error:
            self.send_json(400, {"error": str(error)})
            return
        self.send_json(202, {"job": job_id, "status": "running"})

    def log_message(self, format: str, *args: object) -> None:
        # Avoid logging session content or request headers.
        print("PC sessions API:", format % args)


def main() -> None:
    parser = argparse.ArgumentParser(description="View and continue Codex and Claude Code sessions through Tailscale Serve")
    parser.add_argument("--port", type=int, default=8765)
    args = parser.parse_args()
    server = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    server.daemon_threads = True
    print(f"Serving PC sessions on http://127.0.0.1:{args.port}")
    print("Keep this process running and publish the local port with Tailscale Serve.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
