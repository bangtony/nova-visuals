"""Run the Java config check against a local, isolated Friends service."""
import os
import secrets
import sqlite3
import subprocess
import sys
import tempfile
import threading
from contextlib import closing
from unittest.mock import patch

from werkzeug.serving import make_server


def main():
    with tempfile.TemporaryDirectory() as root, patch.dict(os.environ, STATE_DIRECTORY=root,
            GOOGLE_ID="test", MICROSOFT_ID="test", GOOGLE_SECRET="test"), patch("worlds.start"):
        from app import app, DB, digest
        tokens = [secrets.token_hex(16) for _ in range(2)]
        with closing(sqlite3.connect(DB)) as db, db:
            for token in tokens:
                db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(token), token, 4102444800))
        app.testing = True
        with make_server("127.0.0.1", 0, app) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            url = f"http://127.0.0.1:{server.server_port}/"
            try:
                subprocess.run([*sys.argv[1:], "-Dnova.friends.api="+url, "nova.visuals.ConfigShareTest",
                                *tokens, root], check=True, timeout=90)
            finally:
                server.shutdown()
        client = app.test_client()
        with closing(sqlite3.connect(DB)) as db, db:
            key, = db.execute("SELECT code FROM configs").fetchone()
            db.execute("UPDATE configs SET expires=0")
        headers = {"Authorization": "Bearer "+tokens[1]}
        assert client.post("/", json=dict(op="config", code=key)).status_code == 401
        assert client.post("/", headers=headers, json=dict(op="config", code=key)).status_code == 400
        for values in ({}, {"x": []}, {"x": "A"*5001}, {str(i): "A"*5000 for i in range(14)}):
            assert client.post("/", headers=headers, json=dict(op="publish_config", name="Test", config=values)).status_code == 400
        print("PASS authentication, expiry and payload bounds")


if __name__ == "__main__":
    main()
