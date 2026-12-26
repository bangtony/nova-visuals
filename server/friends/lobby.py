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

# A game that says nothing any more, a question without an answer, a guest who has gone, the rest after a refusal, and how long the
# answer to an invitation can be read. In seconds.
SILENCE, ANSWER, GUEST, AGAIN, TOLD = 70, 60, 12, 30, 20
# The longest picture in Base64. Every answer names it, because a game must not send a larger one to an older service.
ICON = 24000
# What a player wears is one line of numbers, and a game gets at most this many of them.
LOOK, LOOKS = re.compile(r"[a-z0-9,;-]{0,700}"), 100
# A digest of the server on which somebody plays, see near.
ROOMS = re.compile(r"[0-9a-f]{16}")
# So many players stand in one lobby, and somebody whose game does not ask any more has left it after so many seconds.
ROOM, STAY = 6, 12
KINDS = ("menu", "world", "server", "private")

lock = threading.Lock()
games = {}
visits = {}
stays = {}
refused = {}
calls = {}
hushed = {}


def text(value, limit):
    return value.strip() if isinstance(value, str) and len(value) <= limit and value.isprintable() else None


def number(value):
    return value if type(value) == int and 0 <= value < 1000000 else 0


def background(value):
    """The number of a background, see LobbyStage.java. A game from before them shows the first one."""
    return value if type(value) == int and 0 <= value < 100 else 0


def picture(value):
    """A small JPEG or PNG. The game that shows it checks its size before it is unpacked."""
    if not isinstance(value, str) or not value or len(value) > ICON:
        return ""
    try:
        return value if base64.b64decode(value, validate=True).startswith((b"\xff\xd8\xff", b"\x89PNG\r\n\x1a\n")) else ""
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
    look = data.get("look")
    if not isinstance(look, str) or not LOOK.fullmatch(look):
        look = ""
    shown = dict(kind=kind, title=title, address=address if kind == "server" else "", icon=picture(data.get("icon")), player=player, skin=skin,
                 slim=data.get("slim") is True, version=version, count=number(data.get("count")), most=number(data.get("most")), look=look)
    mark = hashlib.sha256(json.dumps(shown).encode()).hexdigest()[:16]
    now = time.monotonic()
    with lock:
        for old in [u for u, g in games.items() if now-g["stamp"] > SILENCE]:
            del games[old]
        room = data.get("room")
        games[uid] = dict(stamp=now, mark=mark, shown=shown, room=room if isinstance(room, str) and ROOMS.fullmatch(room) else "",
                          scene=background(data.get("scene")))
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
        stays.pop(uid, None)
        for key in [key for key, v in visits.items() if uid in (v["host"], v["guest"])]:
            del visits[key]
        for key in [key for key, c in calls.items() if uid in (c["host"], c["guest"])]:
            del calls[key]


def game(uid):
    with lock:
        found = games.get(uid)
        return found if found and time.monotonic()-found["stamp"] <= SILENCE else None


def summary(uid):
    """For the list of friends: the kind of the game, the server, and the name of the world."""
    found = game(uid)
    return tuple(found["shown"][key] for key in ("kind", "address", "title")) if found else ("", "", "")


def looks(friends):
    """What these friends wear in the world that they are in. Returns its mark and the list. Nobody who only sits in the menu is in it."""
    found = [(g["shown"]["player"], g["shown"]["look"]) for g in map(game, friends) if g and g["shown"]["look"] and g["shown"]["kind"] != "menu"]
    found = sorted(found)[:LOOKS]
    return (hashlib.sha256(json.dumps(found).encode()).hexdigest()[:16] if found else "",
            [dict(player=player, look=look) for player, look in found])


def near(uid, room, players):
    """The capes of these players when they are on the same server, by the id of the profile. Nothing else of a stranger is told."""
    if not isinstance(room, str) or not ROOMS.fullmatch(room) or not isinstance(players, list):
        return {}
    wanted = {one for one in players[:60] if isinstance(one, str)}
    now, found = time.monotonic(), {}
    with lock:
        for other, g in games.items():
            if other != uid and g["room"] == room and g["shown"]["player"] in wanted and now-g["stamp"] <= SILENCE:
                cape = next((part for part in g["shown"]["look"].split(";") if part.startswith("c")), "")
                if cape:
                    found[other] = (g["shown"]["player"], cape)
    return found


def together(uid):
    """Everybody who is connected with this player by visits, in the order in which they came. The lock is held."""
    now = time.monotonic()
    for old in [guest for guest, stay in stays.items() if now-stay["stamp"] > STAY]:
        del stays[old]
    near = {}
    for guest, stay in stays.items():
        near.setdefault(guest, []).append(stay["host"])
        near.setdefault(stay["host"], []).append(guest)
    found, todo = {uid}, [uid]
    while todo:
        for other in near.get(todo.pop(), ()):
            if other not in found:
                found.add(other)
                todo.append(other)
    return sorted(found, key=lambda one: (stays[one]["since"] if one in stays else 0, one))


def enter(guest, host):
    """A player looks at the lobby of a friend and so stands in it. False when there is no room for both sides together."""
    with lock:
        now, stay = time.monotonic(), stays.get(guest)
        if stay and stay["host"] == host and now-stay["stamp"] <= STAY:
            stay["stamp"] = now
            return True
        stays.pop(guest, None)
        if len({*together(guest), *together(host)}) > ROOM:
            return False
        stays[guest] = dict(host=host, since=now, stamp=now)
        return True


def dress(uid, value):
    """A player has changed the background of the own lobby. The next place of the game says it again."""
    with lock:
        if uid in games:
            games[uid]["scene"] = background(value)


def scene(uid, friend):
    """The background of the lobby in which this player stands, or in front of which when it is full. It is the one of the host: whoever
    is visited and visits nobody. When players visit each other, it is the one who was visited first."""
    with lock:
        together(uid)
        one, way = uid if uid in stays else friend, []
        while one in stays and one not in way:
            way.append(one)
            one = stays[one]["host"]
        if one in way:
            # The visits are kept in the order in which they began.
            ring = way[way.index(one):]
            one = stays[next(guest for guest in stays if guest in ring)]["host"]
        there = games.get(one)
        return dict(id=there["scene"], own=one == uid) if there else None


def out(guest):
    with lock:
        stays.pop(guest, None)


def party(uid):
    """The others in the lobby of this player."""
    with lock:
        return [one for one in together(uid) if one != uid]


def crew(people):
    """How these players look: id, name and status of each. Returns the mark and the list. Where they play is not in it."""
    found = []
    for uid, name, status in people:
        there = game(uid)
        if there:
            found.append(dict(name=name, status=status, **{key: there["shown"][key] for key in ("player", "skin", "slim", "look")}))
    return hashlib.sha256(json.dumps(found).encode()).hexdigest()[:16] if found else "", found


def tidy(now):
    """The lock is held."""
    for key, c in list(calls.items()):
        if now-c["stamp"] > (ANSWER if c["state"] == "waiting" else TOLD):
            del calls[key]
    for pair in [pair for pair, until in hushed.items() if until < now]:
        del hushed[pair]


def call(host, name, guest, whom):
    """A player asks a friend into the own lobby. Returns None, or a sentence that says why not."""
    there, own = game(guest), game(host)
    if not there:
        return whom + " cannot be invited right now"
    now = time.monotonic()
    with lock:
        tidy(now)
        found = [c for c in calls.values() if c["host"] == host and c["state"] == "waiting"]
        if any(c["guest"] == guest for c in found):
            return None
        people = together(host)
        if guest in people:
            return whom + " is already here"
        if len(people) >= ROOM:
            return "This lobby is full"
        if (host, guest) in hushed or len(found) >= ROOM-1 or len(calls) >= 4000:
            return "Please wait a moment"
        for key in [key for key, c in calls.items() if (c["host"], c["guest"]) == (host, guest)]:
            del calls[key]
        look = own["shown"] if own else {}
        calls[secrets.token_urlsafe(18)] = dict(host=host, guest=guest, name=name, whom=whom, player=look.get("player", ""), skin=look.get("skin", ""),
                                                slim=look.get("slim", False), state="waiting", stamp=now)
    return None


def uncall(host, whom):
    with lock:
        for key in [key for key, c in calls.items() if c["host"] == host and c["whom"] == whom]:
            del calls[key]


def answer(key, guest, yes):
    """The friend has decided. True when the invitation was still there."""
    now = time.monotonic()
    with lock:
        tidy(now)
        c = calls.get(key) if isinstance(key, str) else None
        if not c or c["guest"] != guest or c["state"] != "waiting":
            return False
        c.update(state="accepted" if yes else "declined", stamp=now)
        if not yes:
            hushed[c["host"], guest] = now+AGAIN
        return True


def invitations(uid):
    """The ones that wait for this player, and how the own ones stand."""
    now = time.monotonic()
    with lock:
        tidy(now)
        return ([dict(id=key, name=c["name"], player=c["player"], skin=c["skin"], slim=c["slim"], count=len(together(c["host"])),
                      left=max(1, int(ANSWER-now+c["stamp"]))) for key, c in calls.items() if c["guest"] == uid and c["state"] == "waiting"],
                {c["whom"]: c["state"] for c in calls.values() if c["host"] == uid})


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
