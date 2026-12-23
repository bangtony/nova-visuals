"""Run in a fresh interpreter with no live database or OAuth credentials."""
import os
import secrets
import sqlite3
import tempfile
import time
from contextlib import closing
from unittest.mock import patch
from urllib.parse import parse_qs, urlparse

import jwt
from cryptography.hazmat.primitives.asymmetric import rsa

root = tempfile.TemporaryDirectory()
os.environ.update(STATE_DIRECTORY=root.name, GOOGLE_ID="test-google", MICROSOFT_ID="test-ms", GOOGLE_SECRET="test")
from app import DB, app, digest, KEYS, MS_ISSUER

app.testing = True
client = app.test_client()


def call(who, op, expected=200, **fields):
    result = client.post("/", json=dict(op=op, **fields), headers={"Authorization":"Bearer "+who})
    assert result.status_code == expected, (op, result.data)
    return result.get_json()


def auth_check():
    # Simulate provider responses locally while exercising the normal signature and claim checks.
    private = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    now = int(time.time())
    def sign(**claims):
        return jwt.encode(dict(sub="same-id", exp=now+300, iat=now, **claims), private, algorithm="RS256")
    with patch("app.oauth") as provider, patch.object(KEYS["google"], "get_signing_key_from_jwt") as google, \
            patch.object(KEYS["microsoft"], "get_signing_key_from_jwt") as microsoft:
        google.return_value.key = microsoft.return_value.key = private.public_key()
        for mode in ("state", "nonce", "audience", "valid"):
            start = call("", "google", port=42040)
            args = parse_qs(urlparse(start["url"]).query)
            assert args["code_challenge_method"] == ["S256"]
            provider.return_value = dict(id_token=sign(iss="https://accounts.google.com",
                    nonce="wrong" if mode=="nonce" else args["nonce"][0],
                    aud="wrong" if mode=="audience" else "test-google"))
            result = call("", "finish", {"state":400,"nonce":400,"audience":503,"valid":200}[mode],
                          state="wrong" if mode=="state" else start["state"], ticket=start["ticket"], code="sample")
            call("", "finish", 400, state=start["state"], ticket=start["ticket"], code="sample")
        google_session = result["session"]
        assert call(google_session, "sync")["register"]
        call(google_session, "register", name="GoogleUser")
        provider.return_value = dict(user_code="abc", device_code="device", expires_in=300)
        start = call("", "microsoft")
        provider.return_value = dict(id_token=sign(iss=MS_ISSUER, aud="test-ms"))
        with patch("app.time.time", return_value=now+15):
            result = call("", "finish", ticket=start["ticket"])
        assert call(result["session"], "sync")["register"]
        print("PASS simulated provider exchanges, state, nonce, audience, single use and separate identities")


def main():
    auth_check()
    a,b,c = [secrets.token_urlsafe() for _ in range(3)]
    with closing(sqlite3.connect(DB)) as db, db:
        for t in (a,b,c):
            db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(t),t,4102444800))
    call("bad", "sync", 401)
    assert call(a,"sync")["register"]
    call(a,"register",name="Alice")
    call(b,"register",400,name="aLIce")
    call(b,"register",name="Bob")
    call(c,"register",name="Carol")
    call(a,"invite",peer="Bob")
    call(a,"accept",400,peer="Bob")
    call(a,"send",400,peer="Bob",text="Test",nonce="1")
    assert call(b,"sync")["contacts"][0]["kind"]=="requests"
    call(b,"accept",peer="Alice")
    call(a,"status",status="Invisible",note="Музика")
    assert call(b,"sync")["contacts"][0]["status"]=="Offline"
    for i in range(43):
        call(a,"send",peer="Bob",text="Привіт",nonce=str(i))
    call(a,"send",peer="Bob",text="Привіт",nonce="42")
    assert call(b,"sync")["contacts"][0]["unread"]==43
    assert not call(c,"sync",peer="Alice")["messages"]
    r=call(b,"sync",peer="Alice")
    assert r["older"] and len(r["messages"])==40 and r["messages"][-1]["text"]=="Привіт"
    assert len(call(b,"sync",peer="Alice",before=r["messages"][0]["id"])["messages"])==3
    assert call(a,"sync",peer="Bob")["messages"][-1]["read"]
    call(b,"block",peer="Alice")
    call(a,"invite",400,peer="Bob")
    call(a,"send",400,peer="Bob",text="Test",nonce="test")
    call(b,"unblock",peer="Alice")
    call(a,"invite",peer="Bob")
    call(b,"remove",peer="Alice")
    assert not call(a,"sync")["contacts"]
    call(a,"logout")
    call(a,"sync",401)
    print("PASS sessions, requests, profiles, privacy, chat history, blocking")
    root.cleanup()


if __name__ == "__main__":
    main()
