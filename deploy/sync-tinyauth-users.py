#!/usr/bin/env python3
"""Mirror active non-guest game accounts into Tinyauth's local users file.

Tinyauth reads its local users file only at startup, so a changed users file
triggers a container restart. Existing OIDC sessions live in PostgreSQL and
survive the restart. Password hashes are copied, never plaintext passwords.
"""
from __future__ import annotations

import fcntl
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.request
import uuid

GAME_ENV = "/opt/wenmo-arena/.env"
TINYAUTH_DIR = "/opt/tinyauth"
USERS_FILE = os.path.join(TINYAUTH_DIR, "data", "users.txt")
LOCK_FILE = "/run/lock/wenmo-tinyauth-sync.lock"
PG_CONTAINER = "1Panel-postgresql-ONYJ"
HEALTH_URL = "http://127.0.0.1:9999/api/healthz"
USERNAME_RE = re.compile(r"^[a-zA-Z0-9_]{3,24}$")


def env_value(path: str, key: str) -> str:
    with open(path, encoding="utf-8") as fh:
        for raw in fh:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            name, value = line.split("=", 1)
            if name.strip() == key:
                return value.strip()
    return ""


def sql_string(value: str) -> str:
    return "'" + value.replace("'", "''") + "'"


def main() -> int:
    os.makedirs("/run/lock", exist_ok=True)
    with open(LOCK_FILE, "w", encoding="utf-8") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        return sync()


def sync() -> int:
    issuer = env_value(GAME_ENV, "OAUTH_ISSUER").rstrip("/")
    client_id = env_value(GAME_ENV, "OAUTH_CLIENT_ID")
    if not issuer or not client_id:
        print("game OAuth configuration is incomplete", file=sys.stderr)
        return 1

    query = """SELECT id, username, password_hash, COALESCE(email,'')
FROM users WHERE is_guest=false AND status='active' ORDER BY id;"""
    proc = subprocess.run(
        [
            "docker", "exec", "-i", PG_CONTAINER, "psql", "-U", "paimon",
            "-d", "game", "-At", "-F", "\t", "-v", "ON_ERROR_STOP=1", "-c", query,
        ],
        check=True,
        capture_output=True,
        text=True,
    )
    rows = []
    for line in proc.stdout.splitlines():
        if not line.strip():
            continue
        parts = line.split("\t")
        if len(parts) < 3:
            raise RuntimeError(f"unexpected database row: {line!r}")
        user_id = int(parts[0])
        username = parts[1]
        password_hash = parts[2]
        email = parts[3] if len(parts) > 3 else ""
        if not USERNAME_RE.fullmatch(username):
            raise RuntimeError(f"invalid username in database: {username!r}")
        if not password_hash.startswith("$2"):
            raise RuntimeError(f"unexpected password hash format for {username}")
        rows.append((user_id, username, password_hash, email))

    users_content = "".join(f"{username}:{password_hash}\n" for _, username, password_hash, _ in rows)
    os.makedirs(os.path.dirname(USERS_FILE), exist_ok=True)
    old_content = ""
    try:
        with open(USERS_FILE, encoding="utf-8") as fh:
            old_content = fh.read()
    except FileNotFoundError:
        pass

    changed = old_content != users_content
    if changed:
        fd, tmp_path = tempfile.mkstemp(prefix="users.", dir=os.path.dirname(USERS_FILE))
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as fh:
                fh.write(users_content)
            os.chmod(tmp_path, 0o600)
            os.replace(tmp_path, USERS_FILE)
        finally:
            if os.path.exists(tmp_path):
                os.unlink(tmp_path)

    values = []
    for user_id, username, _, email in rows:
        subject = str(uuid.uuid5(uuid.NAMESPACE_URL, f"{username}:{client_id}"))
        values.append(
            f"({user_id},{sql_string(issuer)},{sql_string(subject)},{sql_string(email)})"
        )
    sql = "BEGIN;\n"
    if values:
        sql += (
            "INSERT INTO oauth_identities(user_id,issuer,subject,email) VALUES\n"
            + ",\n".join(values)
            + "\nON CONFLICT (issuer,subject) DO UPDATE SET user_id=EXCLUDED.user_id, email=EXCLUDED.email;\n"
        )
    sql += "COMMIT;\n"
    subprocess.run(
        [
            "docker", "exec", "-i", PG_CONTAINER, "psql", "-U", "paimon",
            "-d", "game", "-v", "ON_ERROR_STOP=1",
        ],
        input=sql,
        text=True,
        check=True,
        capture_output=True,
    )

    restart = False
    if changed:
        subprocess.run(["docker", "compose", "-f", "/opt/tinyauth/docker-compose.yml", "up", "-d", "--force-recreate"], check=True, capture_output=True, text=True)
        for _ in range(30):
            try:
                with urllib.request.urlopen(HEALTH_URL, timeout=3) as resp:
                    if resp.status == 200:
                        break
            except Exception:
                time.sleep(1)
        else:
            print("tinyauth health check did not recover", file=sys.stderr)
            return 1
        restart = True

    print(f"game users mirrored: {len(rows)}; oauth mappings: {len(values)}; users file changed: {changed}; restarted: {restart}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
