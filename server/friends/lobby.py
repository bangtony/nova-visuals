"""What friends play right now, and who asks to come along.

All of this lives in memory only. It is gone with the last game, and after a restart of the service every game tells it again.
Who may see it is decided by app.py: only friends, and nobody while a player is invisible.
"""
import base64
import binascii
import hashlib
import json
import re
import secrets
import threading
import time

import worlds

# A game that says nothing any more, a question without an answer, a guest who has gone, and the rest after a refusal. In seconds.
SILENCE, ANSWER, GUEST, AGAIN = 70, 60, 12, 30
ICON = 5600
KINDS = ("menu", "world", "server", "private")

lock = threading.Lock()
games = {}
visits = {}
refused = {}


def text(value, limit):
    return value.strip() if isinstance(value, str) and len(value) <= limit and value.isprintable() else None


def number(value):
    return value if type(value) == int and 0 <= value < 1000000 else 0


def picture(value):
    """A small JPEG. The game that shows it checks its size before it is unpacked."""
    if not isinstance(value, str) or not value or len(value) > ICON:
        return ""
    try:
        return value if base64.b64decode(value, validate=True).startswith(b"\xff\xd8\xff") else ""
    except (binascii.Error, ValueError):
        return ""


def place(uid, data):
    """Remembers the game of a player. Returns its mark, or None for nonsense."""
    kind, title, address, version = data.get("kind"), text(data.get("title"), 64), text(data.get("address"), 64), text(data.get("version"), 24)
    player, skin = data.get("player"), data.get("skin")
    if kind not in KINDS or None in (title, address, version) or not isinstance(player, str) or not re.fullmatch(r"\w{1,16}", player, re.ASCII):
        return None
    if not isinstance(skin, str) or not re.fullmatch(r"[0-9a-f]{0,64}", skin):
        skin = ""
    shown = dict(kind=kind, title=title, address=address if kind == "server" else "", icon=picture(data.get("icon")), player=player, skin=skin,
                 slim=data.get("slim") is True, version=version, count=number(data.get("count")), most=number(data.get("most")))
    mark = hashlib.sha256(json.dumps(shown).encode()).hexdigest()[:16]
    now = time.monotonic()
    with lock:
        for old in [u for u, g in games.items() if now-g["stamp"] > SILENCE]:
            del games[old]
        games[uid] = dict(stamp=now, mark=mark, shown=shown)
    return mark


def mark(uid):
    """Every request of a game keeps its entry alive."""
    with lock:
        game = games.get(uid)
        if game:
            game["stamp"] = time.monotonic()
        return game["mark"] if game else ""


def forget(uid):
    with lock:
        games.pop(uid, None)
        for key in [key for key, v in visits.items() if uid in (v["host"], v["guest"])]:
            del visits[key]


def game(uid):
    with lock:
        found = games.get(uid)
        return found if found and time.monotonic()-found["stamp"] <= SILENCE else None


def summary(uid):
    """For the list of friends: the kind of the game and the server."""
    found = game(uid)
    return (found["shown"]["kind"], found["shown"]["address"]) if found else ("", "")


def sweep(now):
    for key, v in list(visits.items()):
        if now-v["polled"] > GUEST or v["state"] == "waiting" and now-v["stamp"] > ANSWER:
            del visits[key]
    for pair in [pair for pair, until in refused.items() if until < now]:
        del refused[pair]


def knock(host, guest, name, data):
    """A guest asks for a way in. Returns the visit, or a sentence that says why not."""
    player = data.get("player")
    if not isinstance(player, str) or not re.fullmatch(r"\w{1,16}", player, re.ASCII):
        return "Invalid player"
    there, own = game(host), game(guest)
    if not there or there["shown"]["kind"] not in ("world", "server"):
        return "This world is closed now"
    now = time.monotonic()
    with lock:
        sweep(now)
        if (host, guest) in refused:
            return "Please wait a moment"
        # A guest stands in front of one door only.
        for key in [key for key, v in visits.items() if v["guest"] == guest]:
            del visits[key]
        if sum(v["host"] == host for v in visits.values()) >= 4 or len(visits) >= 2000:
            return "Please wait a moment"
        key = secrets.token_urlsafe(18)
        look = own["shown"] if own else {}
        visits[key] = dict(host=host, guest=guest, name=name, player=player, offline=data.get("offline") is True, state="waiting",
                           skin=look.get("skin", ""), slim=look.get("slim", False), stamp=now, polled=now, ticket="", address="")
        return dict(id=key, state="waiting")


def visit(key, guest):
    """The guest looks again. Without that the question disappears."""
    now = time.monotonic()
    with lock:
        sweep(now)
        v = visits.get(key) if isinstance(key, str) else None
        if not v or v["guest"] != guest:
            return dict(id="", state="gone")
        v["polled"] = now
        answer = dict(id=key, state=v["state"], ticket=v["ticket"], address=v["address"])
        if v["state"] != "waiting":
            del visits[key]
        return answer


def leave(key, guest):
    with lock:
        if isinstance(key, str) and key in visits and visits[key]["guest"] == guest:
            del visits[key]


def knocks(host):
    """Who stands in front of the door of this player."""
    now = time.monotonic()
    with lock:
        sweep(now)
        return [dict(id=key, name=v["name"], player=v["player"], offline=v["offline"], skin=v["skin"], slim=v["slim"],
                     left=max(1, int(ANSWER-now+v["stamp"])))
                for key, v in visits.items() if v["host"] == host and v["state"] == "waiting"]


def reply(key, host, yes, address):
    """The owner has decided. For a world the answer holds the ticket of the host."""
    now = time.monotonic()
    with lock:
        sweep(now)
        v = visits.get(key) if isinstance(key, str) else None
        if not v or v["host"] != host or v["state"] != "waiting":
            return dict(id="", state="gone")
        if not yes:
            v["state"] = "declined"
            refused[host, v["guest"]] = now+AGAIN
            return dict(id=key, state="declined")
        if address:
            v.update(state="approved", address=address)
            return dict(id=key, state="approved")
        tickets = worlds.door()
        if not tickets:
            v["state"] = "gone"
            return dict(id="", state="gone")
        v.update(state="approved", ticket=tickets[1])
        return dict(id=key, state="approved", ticket=tickets[0])
