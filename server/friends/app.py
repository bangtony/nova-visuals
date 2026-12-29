"""Nova Friends. Serve with one threaded gunicorn worker behind HTTPS."""
import base64
import hashlib
import json
import os
import re
import secrets
import sqlite3
import threading
import time
from contextlib import closing
from pathlib import Path
from urllib.parse import urlencode

import jwt
import requests
from flask import Flask, jsonify, request

import capes
import lobby
import worlds

app = Flask(__name__)
# Only capes and visual configs may be longer than SMALL, and only from somebody who is signed in.
SMALL = 32768
app.config["MAX_CONTENT_LENGTH"] = 720000
DB = Path(os.environ.get("STATE_DIRECTORY", ".")) / "friends.sqlite3"
GOOGLE = os.environ["GOOGLE_ID"]
MS = os.environ["MICROSOFT_ID"]
MS_BASE = "https://login.microsoftonline.com/consumers"
MS_ISSUER = "https://login.microsoftonline.com/9188040d-6c67-4c5b-b112-36a304b66dad/v2.0"
KEYS = {
    "google": jwt.PyJWKClient("https://www.googleapis.com/oauth2/v3/certs", timeout=6),
    "microsoft": jwt.PyJWKClient(MS_BASE + "/discovery/v2.0/keys", timeout=6)
}
flows = {}
lock = threading.Lock()
# A sign-in ends after half a year without the game. Every day of use begins the count anew.
DAY = 86400
LIFE = 180*DAY
SESSIONS = 10


def init():
    with closing(sqlite3.connect(DB)) as db:
        db.executescript("""
        PRAGMA journal_mode=WAL;
        CREATE TABLE IF NOT EXISTS profiles(
          id INTEGER PRIMARY KEY, subject TEXT UNIQUE NOT NULL, name TEXT UNIQUE COLLATE NOCASE NOT NULL,
          status TEXT DEFAULT 'Online', note TEXT DEFAULT '', seen INTEGER DEFAULT 0);
        CREATE TABLE IF NOT EXISTS sessions(
          digest BLOB PRIMARY KEY, subject TEXT NOT NULL, expires INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS links(
          a INTEGER, b INTEGER, sender INTEGER, accepted INTEGER DEFAULT 0, PRIMARY KEY(a,b));
        CREATE INDEX IF NOT EXISTS links_b ON links(b);
        CREATE TABLE IF NOT EXISTS sprays(
          owner INTEGER PRIMARY KEY, room TEXT, x INTEGER, y INTEGER, z INTEGER, face INTEGER, art INTEGER, placed INTEGER);
        CREATE INDEX IF NOT EXISTS sprays_room ON sprays(room,placed);
        CREATE INDEX IF NOT EXISTS sprays_age ON sprays(placed);
        CREATE TABLE IF NOT EXISTS signals(
          owner INTEGER PRIMARY KEY, room TEXT, x INTEGER, y INTEGER, z INTEGER, everyone INTEGER, expires INTEGER);
        CREATE INDEX IF NOT EXISTS signals_room ON signals(room,expires);
        CREATE INDEX IF NOT EXISTS signals_expiry ON signals(expires);
        CREATE TABLE IF NOT EXISTS blocks(owner INTEGER, peer INTEGER, PRIMARY KEY(owner,peer));
        CREATE TABLE IF NOT EXISTS messages(
          id INTEGER PRIMARY KEY, a INTEGER, b INTEGER, sender INTEGER, text TEXT, stamp INTEGER,
          received INTEGER DEFAULT 0, nonce TEXT, UNIQUE(sender,nonce));
        CREATE INDEX IF NOT EXISTS thread ON messages(a,b,id);
        CREATE TABLE IF NOT EXISTS configs(
          code TEXT PRIMARY KEY, owner INTEGER NOT NULL, name TEXT NOT NULL, payload TEXT NOT NULL, expires INTEGER NOT NULL);
        CREATE INDEX IF NOT EXISTS configs_owner ON configs(owner);
        CREATE INDEX IF NOT EXISTS configs_expiry ON configs(expires);
        CREATE TABLE IF NOT EXISTS capes(owner INTEGER, art TEXT, stamp INTEGER, PRIMARY KEY(owner,art));
        CREATE INDEX IF NOT EXISTS capes_art ON capes(art);
        CREATE INDEX IF NOT EXISTS unread ON messages(a,b,sender) WHERE received=0;
        """)
        # A database of an older version gets the new columns and keeps everything else.
        known = {row[1] for row in db.execute("PRAGMA table_info(profiles)")}
        if "active" not in known:
            db.execute("ALTER TABLE profiles ADD COLUMN active INTEGER DEFAULT 0")
        columns = {row[1] for row in db.execute("PRAGMA table_info(signals)")}
        for column, kind in (("kind", "INTEGER DEFAULT 0"), ("target", "TEXT DEFAULT ''"), ("nick", "TEXT DEFAULT ''")):
            if column not in columns:
                db.execute(f"ALTER TABLE signals ADD COLUMN {column} {kind}")
        db.commit()


init()
worlds.start()


def fail(message, code=400):
    return jsonify(error=message), code


def digest(value):
    return hashlib.sha256(value.encode()).digest()


def oauth(url, data):
    return requests.post(url, data=data, timeout=(4, 9), allow_redirects=False).json()


def login(data, op, now):
    with lock:
        for key in [key for key, f in flows.items() if f["expires"] <= now]:
            del flows[key]
        if len(flows) >= 1024 and op in ("google", "microsoft"):
            return fail("Please try again later", 429)
    if op == "google":
        port = data.get("port")
        if type(port) != int or not 1024 <= port <= 65535:
            return fail("Invalid callback")
        flow = dict(provider=op, verifier=secrets.token_urlsafe(48), state=secrets.token_urlsafe(32),
                    nonce=secrets.token_urlsafe(32), expires=now+300,
                    redirect=f"http://127.0.0.1:{port}/nova/google-callback")
        challenge = base64.urlsafe_b64encode(digest(flow["verifier"])).decode().rstrip("=")
        answer = dict(state=flow["state"], url="https://accounts.google.com/o/oauth2/v2/auth?" + urlencode(dict(
            client_id=GOOGLE, redirect_uri=flow["redirect"], response_type="code", response_mode="query",
            scope="openid profile", prompt="select_account", code_challenge_method="S256",
            code_challenge=challenge, state=flow["state"], nonce=flow["nonce"])))
    elif op == "microsoft":
        result = oauth(MS_BASE + "/oauth2/v2.0/devicecode", dict(client_id=MS, scope="openid profile"))
        if "device_code" not in result:
            return fail("Microsoft sign-in unavailable", 503)
        interval = max(5, int(result.get("interval", 5)))
        flow = dict(provider=op, device=result["device_code"], expires=now+min(int(result["expires_in"]), 900),
                    interval=interval, after=now+interval)
        answer = dict(userCode=result["user_code"], wait=interval)
    else:
        ticket = data.get("ticket")
        if not isinstance(ticket, str):
            return fail("Invalid request")
        with lock:
            flow = flows.pop(ticket, None)
        if not flow:
            return fail("Sign-in expired. Try again")
        provider = flow["provider"]
        if provider == "google":
            if data.get("state") != flow["state"] or not isinstance(data.get("code"), str):
                return fail("Invalid sign-in response")
            result = oauth("https://oauth2.googleapis.com/token", dict(
                client_id=GOOGLE, client_secret=os.environ["GOOGLE_SECRET"], code=data["code"],
                redirect_uri=flow["redirect"], code_verifier=flow["verifier"], grant_type="authorization_code"))
        else:
            result = {"error": "authorization_pending"}
            if now >= flow["after"]:
                result = oauth(MS_BASE + "/oauth2/v2.0/token", dict(client_id=MS,
                    grant_type="urn:ietf:params:oauth:grant-type:device_code", device_code=flow["device"]))
                if result.get("error") == "slow_down":
                    flow["interval"] += 5
                flow["after"] = now+flow["interval"]
            if result.get("error") in ("authorization_pending", "slow_down"):
                with lock:
                    flows[ticket] = flow
                return jsonify(wait=max(1, flow["after"]-now))
        token = result.get("id_token")
        if not token:
            return fail("Sign-in declined or expired")
        key = KEYS[provider].get_signing_key_from_jwt(token)
        claims = jwt.decode(token, key.key, algorithms=["RS256"], audience=GOOGLE if provider == "google" else MS,
                            issuer=["accounts.google.com", "https://accounts.google.com"] if provider == "google" else MS_ISSUER,
                            options={"require": ["exp", "iat", "iss", "aud", "sub"]})
        if provider == "google" and claims.get("nonce") != flow["nonce"]:
            return fail("Invalid sign-in response")
        subject = provider + ":" + claims["sub"]
        session = secrets.token_urlsafe(40)
        with closing(sqlite3.connect(DB)) as db, db:
            db.execute("DELETE FROM sessions WHERE expires<=?", (now,))
            db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(session), subject, now+LIFE))
            # Sign-ins that nobody uses any more make room for new ones.
            db.execute("""DELETE FROM sessions WHERE subject=? AND digest NOT IN
                          (SELECT digest FROM sessions WHERE subject=? ORDER BY expires DESC LIMIT ?)""",
                       (subject, subject, SESSIONS))
        return jsonify(session=session)
    ticket = secrets.token_urlsafe(36)
    with lock:
        flows[ticket] = flow
    return jsonify(ticket=ticket, **answer)


def clean(value, limit):
    if not isinstance(value, str) or len(value) > limit or not value.isprintable():
        return None
    return value.strip()


def play(run, me, data, op, now):
    """The lobby: what friends play, and the way to them."""
    uid = me["id"]
    if op == "place":
        mark = lobby.place(uid, data)
        return jsonify(ok=True, mark=mark) if mark else fail("Invalid place")
    if op == "visit":
        return jsonify(visit=lobby.visit(data.get("id"), uid))
    if op == "looks":
        worn, looks = lobby.looks(around(run, uid, now))
        return jsonify(ok=True, worn=worn, looks=looks, near=near(run, uid, now, data))
    if op == "art":
        return jsonify(ok=True, data=capes.read(DB.parent, data.get("id")))
    if op == "crew":
        party, people = lobby.crew(crew(run, uid, now))
        return jsonify(ok=True, party=party, crew=people)
    if op == "scene":
        lobby.dress(uid, data.get("scene"))
        return jsonify(ok=True)
    if op == "out":
        lobby.out(uid)
        return jsonify(ok=True)
    if op == "answer":
        return jsonify(ok=lobby.answer(data.get("id"), uid, data.get("yes") is True))
    if op == "uncall":
        lobby.uncall(uid, clean(data.get("peer"), 20))
        return jsonify(ok=True)
    if op == "leave":
        lobby.leave(data.get("id"), uid)
        return jsonify(ok=True)
    if op == "reply":
        address = clean(data.get("address", ""), 64)
        return fail("Invalid address") if address is None else \
            jsonify(visit=lobby.reply(data.get("id"), uid, data.get("yes") is True, address))
    # Everything below looks at somebody else, and only a friend may do that.
    peer = clean(data.get("peer"), 20)
    other = run("""SELECT p.* FROM profiles p JOIN links l ON l.a=min(p.id,?) AND l.b=max(p.id,?)
                WHERE p.name=? AND l.accepted=1""", (uid, uid, peer)).fetchone()
    if not other:
        return fail("You are no longer friends")
    here = now-other["seen"]<70 and other["status"]!="Invisible"
    if op == "knock":
        if not here:
            return fail(other["name"] + " is offline now")
        if other["status"] == "Busy":
            return fail(other["name"] + " is busy right now")
        answer = lobby.knock(other["id"], uid, me["name"], data)
        return fail(answer) if isinstance(answer, str) else jsonify(visit=answer)
    if op == "call":
        if not here:
            return fail(other["name"] + " is offline now")
        if other["status"] == "Busy":
            return fail(other["name"] + " is busy right now")
        if me["status"] == "Invisible":
            return fail("You are invisible now")
        problem = lobby.call(uid, me["name"], other["id"], other["name"])
        return fail(problem) if problem else jsonify(ok=True)
    # Whoever looks at a lobby stands in it, but an invisible player is seen by nobody. A short look at the game is no visit.
    if op == "peek":
        full = False
    elif here and me["status"] != "Invisible":
        full = not lobby.enter(uid, other["id"])
    else:
        lobby.out(uid)
        full = False
    game = lobby.game(other["id"]) if here else None
    if not game:
        return jsonify(lobby=dict(peer=other["name"], mark="", kind=""))
    scene = None if op == "peek" else lobby.scene(uid, other["id"])
    if game["mark"] == data.get("mark"):
        return jsonify(lobby=dict(peer=other["name"], mark=game["mark"], same=True, full=full), scene=scene)
    return jsonify(lobby=dict(peer=other["name"], mark=game["mark"], full=full, **game["shown"]), scene=scene)


def around(run, uid, now):
    """The friends who are here and do not hide."""
    return [r["id"] for r in run("""SELECT p.id FROM links l JOIN profiles p ON p.id=CASE WHEN l.a=? THEN l.b ELSE l.a END
            WHERE (l.a=? OR l.b=?) AND l.accepted=1 AND p.seen>? AND p.status!='Invisible'""", (uid, uid, uid, now-70))]


def near(run, uid, now, data):
    """The capes of the players whom this one sees on the same server: nobody who hides, and nobody who is blocked by one side."""
    found = lobby.near(uid, data.get("room"), data.get("near"))
    if not found:
        return []
    known = {r["id"] for r in run(f"""SELECT id FROM profiles p WHERE id IN ({",".join("?"*len(found))}) AND seen>? AND status!='Invisible'
             AND NOT EXISTS(SELECT 1 FROM blocks WHERE owner=p.id AND peer=? OR owner=? AND peer=p.id)""", (*found, now-70, uid, uid))}
    return [dict(player=player, look=look) for one, (player, look) in found.items() if one in known]


def crew(run, uid, now):
    """Who stands in the same lobby: no one who hides, and no one who is blocked by this player or has blocked them."""
    others = lobby.party(uid)
    if not others:
        return []
    known = {r["id"]: r for r in run(f"""SELECT id,name,status FROM profiles p WHERE id IN ({",".join("?"*len(others))})
             AND seen>? AND status!='Invisible' AND NOT EXISTS(SELECT 1 FROM blocks WHERE owner=p.id AND peer=? OR owner=? AND peer=p.id)""",
             (*others, now-70, uid, uid))}
    return [(one, known[one]["name"], known[one]["status"]) for one in others if one in known]


def fresh(run, uid):
    """Changes with every new message and request, so that a game in play asks for the whole list only when it has to."""
    return run("""SELECT ifnull(sum(l.accepted=0 AND l.sender!=?),0)||'.'||count(*)||'.'||
               ifnull(max((SELECT max(id) FROM messages WHERE a=l.a AND b=l.b AND sender!=?)),0)
               FROM links l WHERE l.a=? OR l.b=?""", (uid,)*4).fetchone()[0]


def pulse(run, uid, now):
    """What every short question of a game brings back, too."""
    calls, called = lobby.invitations(uid)
    return dict(knocks=lobby.knocks(uid), fresh=fresh(run, uid), worn=lobby.looks(around(run, uid, now))[0], calls=calls, called=called, picture=lobby.ICON,
                capes=capes.MOST)


def markers(run, me, data, now):
    """One temporary signal per account. The room is a client-reported filter, not proof of membership."""
    room = data.get("room")
    if not isinstance(room, str) or not re.fullmatch(r"[a-f0-9-]{36}", room):
        return None
    uid = me["id"]
    signal = data.get("signal")
    if data.get("withdraw") is True:
        run("DELETE FROM signals WHERE owner=? AND room=?", (uid, room))
    elif isinstance(signal, dict) and me["status"] != "Invisible":
        coords = [signal.get(axis) for axis in "xyz"]
        if all(type(v) is int and abs(v) <= 30000000 for v in coords):
            run("DELETE FROM signals WHERE expires<=?", (now,))
            kind = signal.get("kind", 0)
            target, nick = signal.get("target", ""), signal.get("nick", "")
            if type(kind) is not int or kind not in range(3):
                kind = 0
            if not isinstance(target, str) or not re.fullmatch(r"[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}", target):
                target = ""
            if not target or not isinstance(nick, str) or not re.fullmatch(r"[A-Za-z0-9_]{1,16}", nick):
                nick = ""
            run("""INSERT OR REPLACE INTO signals(owner,room,x,y,z,everyone,expires,kind,target,nick)
                   VALUES(?,?,?,?,?,?,?,?,?,?)""",
                (uid, room, *coords, signal.get("everyone") is True, now + 30, kind, target, nick))
    return [dict(row) for row in run("""
        SELECT p.name AS owner,s.x,s.y,s.z,s.kind,s.target,s.nick,s.expires-:now AS seconds
        FROM signals s JOIN profiles p ON p.id=s.owner
        WHERE s.room=:room AND s.expires>:now AND p.status!='Invisible'
        AND NOT EXISTS(SELECT 1 FROM blocks WHERE (owner=:uid AND peer=p.id) OR (owner=p.id AND peer=:uid))
        AND (p.id=:uid OR s.everyone=1 OR EXISTS(
            SELECT 1 FROM links WHERE a=min(p.id,:uid) AND b=max(p.id,:uid) AND accepted=1))
        ORDER BY p.id=:uid DESC,s.expires DESC LIMIT 32""", dict(uid=uid, room=room, now=now))]


def graffiti(run, me, data, now):
    """One public decal per account. A room is a client-provided filter, not an access boundary."""
    room = data.get("sprayRoom")
    if not isinstance(room, str) or not re.fullmatch(r"[a-f0-9-]{36}", room):
        return None
    uid = me["id"]
    paint = data.get("spray")
    if run("SELECT 1 FROM sprays WHERE placed<=? LIMIT 1", (now-30,)).fetchone():
        run("DELETE FROM sprays WHERE placed<=?", (now-30,))
    if isinstance(paint, dict) and me["status"] != "Invisible":
        values = [paint.get(field) for field in ("x", "y", "z", "face", "art")]
        if (all(type(v) is int and abs(v) <= 30000000 for v in values)
                and values[3] in range(6) and values[4] in range(6)):
            run("""INSERT INTO sprays VALUES(?,?,?,?,?,?,?,?)
                   ON CONFLICT(owner) DO UPDATE SET room=excluded.room,x=excluded.x,y=excluded.y,z=excluded.z,
                   face=excluded.face,art=excluded.art,placed=excluded.placed WHERE sprays.placed<=excluded.placed-5""",
                (uid, room, *values, now))
    return [dict(row) for row in run("""
        SELECT p.name AS owner,s.x,s.y,s.z,s.face,s.art,s.placed+30-:now AS seconds
        FROM sprays s JOIN profiles p ON p.id=s.owner
        WHERE s.room=:room AND s.placed>:now-30 AND p.status!='Invisible'
        AND NOT EXISTS(SELECT 1 FROM blocks WHERE (owner=:uid AND peer=p.id) OR (owner=p.id AND peer=:uid))
        ORDER BY p.id=:uid DESC,s.placed DESC LIMIT 32""", dict(uid=uid, room=room, now=now))]


def config(run, uid, data, now):
    """A code names one immutable snapshot. Re-sharing refreshes the same code."""
    if data["op"] == "config":
        code = data.get("code")
        if not isinstance(code, str) or not re.fullmatch(r"[A-F0-9]{16}", code):
            return fail("Invalid config code")
        row = run("SELECT name,payload FROM configs WHERE code=? AND expires>?", (code, now)).fetchone()
        if not row:
            return fail("Invalid config code")
        return jsonify(name=row["name"], config=json.loads(row["payload"]), code=code)
    name, values = clean(data.get("name"), 32), data.get("config")
    if (not name or not isinstance(values, dict) or not 1 <= len(values) <= 1500
            or not all(re.fullmatch(r"[a-zA-Z0-9_.:/-]{1,128}", k) and isinstance(v, str)
                       and len(v) <= 5000 and v.isascii() and v.isprintable() for k, v in values.items())):
        return fail("Invalid config")
    payload = json.dumps(values, sort_keys=True, separators=(",", ":"))
    if len(payload) > 65536:
        return fail("Config too large")
    run("DELETE FROM configs WHERE expires<=?", (now,))
    expires = now + 90 * DAY
    old = run("SELECT code FROM configs WHERE owner=? AND name=? AND payload=?", (uid, name, payload)).fetchone()
    if old:
        run("UPDATE configs SET expires=? WHERE code=?", (expires, old["code"]))
        return jsonify(code=old["code"])
    if run("SELECT count(*) FROM configs WHERE owner=?", (uid,)).fetchone()[0] >= 100:
        return fail("Config sharing limit reached")
    code = secrets.token_hex(8).upper()
    run("INSERT INTO configs VALUES(?,?,?,?,?)", (code, uid, name, payload, expires))
    return jsonify(code=code)


def social(db, data, op, now, session):
    db.row_factory = sqlite3.Row
    run = db.execute
    light = op in ("ping", "place", "lobby", "looks", "crew", "out", "knock", "visit", "leave", "reply", "peek", "call", "uncall", "answer", "art", "scene")
    if not light:
        db.execute("BEGIN IMMEDIATE")
    auth = run("SELECT subject,expires FROM sessions WHERE digest=? AND expires>?", (session, now)).fetchone()
    if not auth:
        return fail("Please sign in again", 401)
    if auth["expires"] < now+LIFE-DAY:
        run("UPDATE sessions SET expires=? WHERE digest=?", (now+LIFE, session))
    subject = auth["subject"]
    if op == "logout":
        run("DELETE FROM sessions WHERE digest=?", (session,))
        me = run("SELECT id FROM profiles WHERE subject=?", (subject,)).fetchone()
        if me:
            run("DELETE FROM signals WHERE owner=?", (me["id"],))
            run("DELETE FROM sprays WHERE owner=?", (me["id"],))
            lobby.forget(me["id"])
        if not run("SELECT 1 FROM sessions WHERE subject=? AND expires>?", (subject, now)).fetchone():
            run("UPDATE profiles SET seen=0 WHERE subject=?", (subject,))
        return jsonify(ok=True)
    me = run("SELECT * FROM profiles WHERE subject=?", (subject,)).fetchone()
    if op == "register" and not me:
        name = clean(data.get("name"), 20)
        if not name or not re.fullmatch(r"[A-Za-z0-9_]{3,20}", name):
            return fail("Use 3–20 letters, numbers or underscores")
        try:
            run("INSERT INTO profiles(subject,name) VALUES(?,?)", (subject, name))
        except sqlite3.IntegrityError:
            return fail("That name is taken")
        me = run("SELECT * FROM profiles WHERE subject=?", (subject,)).fetchone()
    if not me:
        return jsonify(register=True)
    uid = me["id"]
    if now-me["seen"] >= 12:
        # Friends see "active". It stands still while somebody is invisible, or it would give them away.
        run("UPDATE profiles SET seen=?,active=CASE status WHEN 'Invisible' THEN active ELSE ? END WHERE id=?", (now, now, uid))
    # The mark tells a game whether the service still knows what it plays.
    mark = lobby.mark(uid)
    sprays = graffiti(run, me, data, now) if op in ("ping", "sync") else None
    signals = markers(run, me, data, now) if op in ("ping", "sync") else None
    if op == "ping":
        return jsonify(ok=True, mark=mark, sprays=sprays, signals=signals, **pulse(run, uid, now))
    if light:
        return play(run, me, data, op, now)
    if op in ("publish_config", "config"):
        return config(run, uid, data, now)
    if op == "cape":
        art, problem = capes.keep(run, DB.parent, uid, data, now)
        return fail(problem) if problem else jsonify(ok=True, art=art)
    if op == "status":
        status, note = data.get("status"), clean(data.get("note", ""), 48)
        if status not in ("Online", "Away", "Busy", "Invisible") or note is None:
            return fail("Invalid status")
        run("UPDATE profiles SET status=?,note=? WHERE id=?", (status, note, uid))
        me = run("SELECT * FROM profiles WHERE id=?", (uid,)).fetchone()

    peer = clean(data.get("peer", ""), 20)
    messages, older, thread = [], False, ""
    if op in ("invite", "accept", "remove", "block", "unblock", "send") or peer:
        other = run("SELECT id,name FROM profiles WHERE name=?", (peer,)).fetchone()
        if not other or other["id"] == uid:
            return fail("Check the nickname")
        pid = other["id"]
        a, b = sorted((uid, pid))
        pair = (a, b)
        link = run("SELECT * FROM links WHERE a=? AND b=?", pair).fetchone()
        if op == "unblock":
            run("DELETE FROM blocks WHERE owner=? AND peer=?", (uid, pid))
        elif op == "block":
            run("INSERT OR IGNORE INTO blocks VALUES(?,?)", (uid, pid))
            run("DELETE FROM links WHERE a=? AND b=?", pair)
        elif op == "invite":
            if link:
                return fail("Already connected or pending")
            if run("SELECT 1 FROM blocks WHERE (owner=? AND peer=?) OR (owner=? AND peer=?)",
                   (uid, pid, pid, uid)).fetchone():
                return fail("Request unavailable")
            if run("SELECT count(*) FROM links WHERE sender=? AND accepted=0", (uid,)).fetchone()[0] >= 30:
                return fail("Too many pending requests")
            run("INSERT INTO links(a,b,sender) VALUES(?,?,?)", (a, b, uid))
        elif op == "remove":
            run("DELETE FROM links WHERE a=? AND b=?", pair)
        elif op == "accept":
            if not link or link["sender"] != pid or link["accepted"]:
                return fail("Request unavailable")
            run("UPDATE links SET accepted=1 WHERE a=? AND b=?", pair)
        elif not link or not link["accepted"]:
            if op == "send":
                return fail("You are no longer friends")
        else:
            thread = other["name"]
            if op == "send":
                text, nonce = clean(data.get("text"), 320), clean(data.get("nonce"), 48)
                if not text or not nonce:
                    return fail("Invalid message")
                run("INSERT OR IGNORE INTO messages(a,b,sender,text,stamp,nonce) VALUES(?,?,?,?,?,?)",
                    (a,b,uid,text,now,nonce))
            before = data.get("before", 0)
            if type(before) != int or not 0 <= before < 2**63:
                return fail("Invalid page")
            rows = run("""SELECT id,text,sender,stamp,received FROM messages
                        WHERE a=? AND b=? AND id<? ORDER BY id DESC LIMIT 41""",
                       (a,b,before or 2**63-1)).fetchall()
            older = len(rows)>40
            if not before:
                run("UPDATE messages SET received=1 WHERE a=? AND b=? AND sender=? AND received=0", (a,b,pid))
            messages = [dict(id=r["id"], text=r["text"], mine=r["sender"]==uid, stamp=r["stamp"],
                             read=bool(r["received"])) for r in reversed(rows[:40])]

    contacts = []
    for r in run("""SELECT p.*,l.sender,l.accepted,
                m.id AS last,m.text AS last_text,m.sender AS last_sender,m.stamp AS last_stamp,m.received AS last_read,
                (SELECT count(*) FROM messages WHERE a=l.a AND b=l.b AND sender=p.id AND received=0) AS unread
                FROM links l JOIN profiles p ON p.id=CASE WHEN l.a=? THEN l.b ELSE l.a END
                LEFT JOIN messages m ON m.id=(SELECT max(id) FROM messages WHERE a=l.a AND b=l.b)
                WHERE l.a=? OR l.b=? ORDER BY p.name""", (uid,uid,uid)):
        kind = "friends" if r["accepted"] else "sent" if r["sender"]==uid else "requests"
        active = r["accepted"] and now-r["seen"]<70 and r["status"]!="Invisible"
        contact = dict(name=r["name"], kind=kind, status=r["status"] if active else "Offline",
                       note=r["note"] if r["accepted"] else "", unread=r["unread"] if r["accepted"] else 0)
        if r["accepted"]:
            kind, place, title = lobby.summary(r["id"]) if active else ("", "", "")
            contact.update(seen=r["active"], place=place, game=kind, title=title)
            if r["last"]:
                contact["last"] = dict(id=r["last"], text=r["last_text"][:80], mine=r["last_sender"]==uid,
                                       stamp=r["last_stamp"], read=bool(r["last_read"]))
        contacts.append(contact)
    for r in run("SELECT name FROM blocks JOIN profiles ON peer=id WHERE owner=? ORDER BY name", (uid,)):
        contacts.append(dict(name=r["name"],kind="blocked",status="Offline",note="",unread=0))
    return jsonify(sprays=sprays, signals=signals, name=me["name"], status=me["status"], note=me["note"], contacts=contacts,
                   peer=thread, messages=messages, older=older, mark=mark, party=lobby.crew(crew(run, uid, now))[0],
                   **pulse(run, uid, now))


@app.post("/")
def api():
    header = request.headers.get("Authorization", "")
    if (request.content_length or SMALL+1) > SMALL:
        # Before anything so long is read.
        with closing(sqlite3.connect(DB)) as db:
            if not db.execute("SELECT 1 FROM sessions WHERE digest=? AND expires>?", (digest(header[7:]), int(time.time()))).fetchone():
                return fail("Please sign in", 401)
    data = request.get_json()
    if not isinstance(data, dict):
        return fail("Invalid input")
    op = data.get("op")
    if op not in ("cape", "publish_config") and (request.content_length or 0) > SMALL:
        return fail("Invalid input", 413)
    if op in ("google", "microsoft", "finish"):
        try:
            return login(data, op, int(time.time()))
        except (requests.RequestException, jwt.PyJWTError, ValueError, KeyError):
            return fail("Could not verify sign-in", 503)
    if not header.startswith("Bearer "):
        return fail("Please sign in", 401)
    with closing(sqlite3.connect(DB)) as db, db:
        return social(db, data, op, int(time.time()), digest(header[7:]))


@app.after_request
def private(response):
    response.headers["Cache-Control"] = "no-store"
    return response
