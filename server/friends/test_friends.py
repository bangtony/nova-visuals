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
import base64
import capes
import lobby
from app import DAY, DB, LIFE, app, digest, KEYS, MS_ISSUER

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


def graffiti_check(a, b, c):
    room = "12345678-1111-2222-3333-123456789abc"
    paint = dict(x=-7, y=60, z=102, face=2, art=5)

    def see(who, **fields):
        return call(who, "ping", sprayRoom=room, **fields)["sprays"]

    for invalid in (dict(art=6), dict(x=True), dict(face=-1), dict(y=30000001)):
        assert not see(a, spray=paint | invalid)
    with patch("app.time.time", return_value=int(time.time())) as clock:
        assert see(a, spray=paint)[0]["owner"] == "Alice"
        assert see(b) == call(c, "sync", sprayRoom=room)["sprays"] == [dict(paint, owner="Alice", seconds=30)]
        assert not call(c, "ping", sprayRoom=room.replace("1", "9"))["sprays"]
        assert see(a, spray=dict(paint, art=1))[0]["art"] == 5
        call(c, "block", peer="Alice")
        assert not see(c)
        call(c, "unblock", peer="Alice")
        clock.return_value += 5
        assert len(see(a, spray=dict(paint, art=1))) == 1 and see(b)[0]["art"] == 1
        call(a, "status", status="Invisible", note="")
        assert not see(b)
        clock.return_value += 6
        assert not see(a, spray=paint)
        call(a, "status", status="Online", note="")
        assert see(b)[0]["seconds"] == 24
        clock.return_value += 24
        assert not see(c)


def marker_check(a, b, c):
    """Alice and Bob are friends. Carol is another player in their room."""
    room = "12345678-1111-2222-3333-123456789abc"
    signal = dict(x=-7, y=60, z=102, kind=0, target="aaaa1111-2222-3333-4444-555555555555", nick="Target")
    call(a, "ping", room=room, signal=signal)
    marker, = call(b, "sync", room=room)["signals"]
    assert marker["owner"] == "Alice" and 0 < marker["seconds"] <= 30
    assert all(marker[k] == v for k, v in signal.items())
    assert not call(c, "ping", room=room)["signals"]
    call(a, "sync", room=room, signal=dict(signal, everyone=True))
    assert call(c, "ping", room=room)["signals"]
    assert not call(c, "ping", room=room.replace("1", "9"))["signals"]
    call(c, "block", peer="Alice")
    assert not call(c, "ping", room=room)["signals"]
    call(c, "unblock", peer="Alice")
    call(a, "status", status="Invisible", note="")
    assert not call(b, "ping", room=room)["signals"]
    call(a, "status", status="Online", note="")
    call(a, "ping", room=room, withdraw=True)
    assert not call(b, "ping", room=room)["signals"]


def presence_check(a, b):
    """Alice and Bob are friends, Alice is invisible and has written the last message."""
    def alice(): return next(c for c in call(b,"sync")["contacts"] if c["name"]=="Alice")
    seen = alice()["seen"]
    game = dict(kind="server", title="play.example.net", address="play.example.net", icon="", version="26.3", player="Alice_MC", skin="", slim=False)
    mark = call(a,"place",**game)["mark"]
    assert call(a,"ping")["mark"]==call(a,"sync")["mark"]==mark
    hidden = alice()
    assert hidden["status"]=="Offline" and hidden["place"]==hidden["game"]=="" and hidden["seen"]==seen
    assert call(b,"lobby",peer="Alice")["lobby"]["kind"]==""
    call(b,"knock",400,peer="Alice",player="Bob_MC")
    assert hidden["last"]["text"]=="Привіт" and not hidden["last"]["mine"]
    call(a,"status",status="Online",note="")
    assert alice()["place"]=="play.example.net" and alice()["game"]=="server"
    call(a,"place",400,kind="server")
    call(a,"place",**(game | dict(kind="menu")))
    assert alice()["place"]=="" and alice()["game"]=="menu"
    print("PASS last seen, shared server, last message")


def lobby_check(a, b, c):
    """Bob wants to visit the world of Alice. Carol knows neither of them."""
    game = dict(kind="world", title="Castle", address="", icon="", version="26.3", player="Alice_MC", skin="", slim=False, count=1, most=8)
    call(a,"place",**game)
    seen = call(b,"lobby",peer="Alice")["lobby"]
    assert seen["title"]=="Castle" and seen["player"]=="Alice_MC"
    assert call(b,"lobby",peer="Alice",mark=seen["mark"])["lobby"]["same"]
    call(c,"lobby",400,peer="Alice")
    call(c,"knock",400,peer="Alice",player="Carol_MC")
    call(a,"status",status="Busy",note="")
    call(b,"knock",400,peer="Alice",player="Bob_MC")
    call(a,"status",status="Online",note="")
    visit = call(b,"knock",peer="Alice",player="Bob_MC")["visit"]
    assert call(a,"ping")["knocks"][0]["name"]=="Bob" and not call(b,"ping")["knocks"]
    assert call(c,"reply",id=visit["id"],yes=True)["visit"]["state"]=="gone"
    ticket = call(a,"reply",id=visit["id"],yes=True)["visit"]["ticket"]
    answer = call(b,"visit",id=visit["id"])["visit"]
    assert answer["state"]=="approved" and answer["ticket"] and answer["ticket"]!=ticket
    visit = call(b,"knock",peer="Alice",player="Bob_MC")["visit"]
    call(b,"leave",id=visit["id"])
    assert not call(a,"sync")["knocks"]
    before, other = call(b,"ping")["fresh"], call(a,"ping")["fresh"]
    call(b,"send",peer="Alice",text="On my way",nonce="way")
    assert call(b,"ping")["fresh"]==before and call(a,"ping")["fresh"]!=other
    print("PASS lobby")


def capes_check(a, b, c):
    """Alice and Bob are friends, and nobody of them knows Carol. All of them play on the same server."""
    def picture(text, size=0): return b"NVC1"+bytes(8)+b"\x89PNG\r\n\x1a\n"+text+bytes(size)
    def coded(data): return base64.b64encode(data).decode()
    def send(who, data, expected=200): return call(who, "cape", expected, id=capes.name(data), data=coded(data))
    folder = DB.parent/"capes"
    assert call(a,"ping")["capes"]==capes.MOST
    flag = picture(b"flag")
    name = capes.name(flag)
    assert call(a,"cape",id=name)["art"]=="" and call(b,"art",id=name).get("data") is None
    assert send(a,flag)["art"]==name==call(b,"cape",id=name)["art"]
    assert call(c,"art",id=name)["data"]==coded(flag)
    for bad in (dict(id=name,data=coded(picture(b"other"))), dict(id="../app.py"), dict(id=5), dict(), dict(id=name,data="?"), dict(id=name,data=None)):
        call(a,"cape",400,**bad)
    gif = b"NVC1"+bytes(8)+b"GIF89a"
    call(a,"cape",400,id=capes.name(gif),data=coded(gif))
    assert call(a,"art",id="../friends.sqlite3")["data"] is None
    # The largest picture passes, one byte more does not, and nothing long is read from a stranger or for something else.
    large = picture(b"", capes.MOST-20)
    assert len(large)==capes.MOST and send(c,large)["art"]
    more = large+b"0"
    send(c,more,400)
    call("nobody","cape",401,id=name,data=coded(large))
    call(a,"ping",413,data=coded(large))
    # Only the last pictures of a player stay, but one that somebody else wears too is not lost.
    for i in range(capes.KEEP):
        send(a,picture(b"%d"%i))
    assert (folder/name).is_file()
    for i in range(capes.KEEP):
        send(b,picture(b"b%d"%i))
    assert not (folder/name).exists() and len(list(folder.iterdir()))==2*capes.KEEP+1
    capes.sent.clear()
    with patch.object(capes,"HOUR",2):
        for i in range(2):
            send(c,picture(b"c%d"%i))
        send(c,picture(b"c2"),400)

    # The capes of strangers on the same server.
    room, look = "0123456789abcdef", "w1,2,3;c6,0,1,2,3,1,100,80,100,115,100,25,5,7;a1"
    def place(who, player, **more):
        call(who,"place",**(dict(kind="server",title="",address="",icon="",version="26.3",player=player,skin="",slim=False,look=look,room=room) | more))
    def seen(who, room=room, near=("Alice_MC","Bob_MC","Carol_MC")): return {one["player"]: one["look"] for one in call(who,"looks",room=room,near=near)["near"]}
    place(a,"Alice_MC")
    place(b,"Bob_MC")
    place(c,"Carol_MC")
    cape = look.split(";")[1]
    assert seen(c)=={"Alice_MC":cape,"Bob_MC":cape} and seen(a)=={"Bob_MC":cape,"Carol_MC":cape}
    assert seen(c,near=["Alice_MC"])=={"Alice_MC":cape} and seen(c,near=[])==seen(c,near="Alice_MC")==seen(c,near=[5,None])=={}
    assert seen(c,room="f"*16)==seen(c,room="")==seen(c,room=None)=={} and call(c,"looks")["near"]==[]
    place(a,"Alice_MC",look="w1,2,3")
    assert seen(c)=={"Bob_MC":cape}
    place(a,"Alice_MC",room="0"*16)
    assert "Alice_MC" not in seen(c)
    place(a,"Alice_MC")
    call(a,"status",status="Invisible")
    assert "Alice_MC" not in seen(c)
    call(a,"status",status="Online")
    call(a,"block",peer="Carol")
    assert "Alice_MC" not in seen(c) and "Carol_MC" not in seen(a) and "Bob_MC" in seen(c)
    call(a,"unblock",peer="Carol")
    assert "Alice_MC" in seen(c)
    print("PASS capes")


def looks_check(a, b, c):
    """Friends see what the others wear, and nobody else does."""
    game = dict(kind="server", title="play.example.net", address="play.example.net", icon="", version="26.3", player="Alice_MC", skin="", slim=False, count=3, most=0)
    call(a,"place",**game)
    assert call(b,"ping")["worn"]=="" and call(b,"looks")["looks"]==[]
    first = call(a,"place",**game,look="w1,0,16777215;a6,1,2")["mark"]
    worn = call(b,"ping")["worn"]
    seen = call(b,"looks")
    assert worn and seen["worn"]==worn==call(b,"sync")["worn"] and seen["looks"]==[dict(player="Alice_MC",look="w1,0,16777215;a6,1,2")]
    assert call(b,"lobby",peer="Alice")["lobby"]["look"]=="w1,0,16777215;a6,1,2"
    assert call(a,"place",**game,look="w0,0,1")["mark"]!=first and call(b,"ping")["worn"]!=worn
    assert call(a,"ping")["worn"]==call(c,"ping")["worn"]=="" and call(c,"looks")["looks"]==[]
    for bad in ("<b>", "w"*701, 7, None, "w1\n"):
        call(a,"place",**game,look=bad)
        assert call(b,"looks")["looks"]==[], bad
    call(a,"place",**(game | dict(kind="menu")),look="w0,0,1")
    assert call(b,"ping")["worn"]=="" and call(b,"lobby",peer="Alice")["lobby"]["look"]=="w0,0,1"
    call(a,"place",**game,look="w0,0,1")
    call(a,"status",status="Invisible",note="")
    assert call(b,"ping")["worn"]=="" and call(b,"looks")["looks"]==[]
    call(a,"status",status="Online",note="")
    assert call(b,"ping")["worn"]
    print("PASS looks")


def scene_check(names):
    """The host chooses the background of a lobby, and all guests see it, also the ones of a guest."""
    who = {}
    def place(name, scene):
        call(who[name], "place", kind="menu", title="", address="", icon="", version="26.3", player=name+"_MC", skin="", slim=False, count=0, most=0, look="", scene=scene)
    def visit(name, peer):
        return call(who[name], "lobby", peer=peer)["scene"]
    for i, name in enumerate(names):
        who[name] = secrets.token_urlsafe()
        with closing(sqlite3.connect(DB)) as db, db:
            db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(who[name]), "scene:"+name, int(time.time())+3600))
        call(who[name], "register", name=name)
        place(name, i+1)
        if i:
            call(who[names[i-1]], "invite", peer=name)
            call(who[name], "accept", peer=names[i-1])
    a, b, c = names
    assert visit(b, a) == dict(id=1, own=False) and visit(c, b) == dict(id=1, own=False)
    # A change of the host comes with the next question, one of a guest changes nothing.
    call(who[a], "scene", scene=3)
    call(who[b], "scene", scene=2)
    assert visit(b, a)["id"] == 3 and visit(c, b)["id"] == 3
    # Both visit each other: whoever was visited first is still the host.
    assert visit(a, b) == dict(id=3, own=True) and visit(b, a) == dict(id=3, own=False)
    call(who[a], "out")
    call(who[b], "out")
    assert visit(c, b) == dict(id=2, own=False)
    place(b, 2.5)
    assert visit(c, b)["id"] == 0 and call(who[c], "peek", peer=b).get("scene") is None
    call(who[c], "out")
    print("PASS background of a lobby")


def crew_check(names):
    """Up to six players stand in one lobby, and everybody in it sees the same people."""
    who = {}
    for name in names:
        who[name] = secrets.token_urlsafe()
        with closing(sqlite3.connect(DB)) as db, db:
            db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(who[name]), "crew:"+name, int(time.time())+3600))
        call(who[name], "register", name=name)
        call(who[name], "place", kind="menu", title="", address="", icon="", version="26.3", player=name+"_MC", skin="", slim=False, count=0, most=0, look="w1")
    host, *guests = names
    def friends(one, other):
        call(who[one], "invite", peer=other)
        call(who[other], "accept", peer=one)
    def seen(name):
        return [c["name"] for c in call(who[name], "crew")["crew"]]
    def visit(name, peer=host):
        return call(who[name], "lobby", peer=peer)["lobby"]
    for guest in guests:
        friends(host, guest)
    assert call(who[host], "sync")["party"] == "" and seen(host) == []
    for guest in guests[:5]:
        assert visit(guest)["full"] is False
    assert seen(host) == guests[:5] and seen(guests[0]) == [host, *guests[1:5]]
    mark = call(who[host], "sync")["party"]
    assert mark and call(who[host], "crew")["party"] == mark
    first = call(who[guests[0]], "crew")["crew"][1]
    assert first == dict(name=guests[1], status="Online", player=guests[1]+"_MC", skin="", slim=False, look="w1")
    # The seventh sees the friend, but stands outside.
    assert visit(guests[5])["full"] is True and seen(guests[5]) == [] and len(seen(host)) == 5
    call(who[guests[4]], "out")
    assert call(who[host], "sync")["party"] != mark and visit(guests[5])["full"] is False and seen(host) == [*guests[:4], guests[5]]
    # Two lobbies become one only when all of them have room.
    friends(guests[4], guests[0])
    assert visit(guests[4], guests[0])["full"] is True
    call(who[guests[5]], "out")
    assert visit(guests[4], guests[0])["full"] is False and seen(host) == guests[:5]
    # Nobody sees who hides or is blocked.
    call(who[guests[1]], "status", status="Invisible", note="")
    assert guests[1] not in seen(host) and visit(guests[1]) and guests[1] not in seen(guests[0]) and seen(guests[1]) == []
    call(who[guests[1]], "status", status="Online", note="")
    assert visit(guests[1])["full"] is False
    call(who[guests[2]], "block", peer=guests[3])
    assert guests[2] not in seen(guests[3]) and guests[3] not in seen(guests[2]) and guests[2] in seen(host)
    # A game that does not ask any more has left.
    for stay in lobby.stays.values():
        stay["stamp"] -= lobby.STAY+1
    assert seen(host) == [] and call(who[host], "sync")["party"] == ""
    print("PASS lobby of six")


def call_check(a, b, c):
    """Alice asks Bob into her lobby. Carol knows neither of them."""
    game = dict(kind="world", title="Castle", address="", icon="", version="26.3", player="Alice_MC", skin="", slim=False, count=1, most=8)
    call(a,"place",**game)
    call(b,"place",**(game | dict(title="Tower", player="Bob_MC")))
    call(b,"out")
    assert next(x for x in call(b,"sync")["contacts"] if x["name"]=="Alice")["title"]=="Castle"
    # A short look is no visit.
    assert call(b,"peek",peer="Alice")["lobby"]["title"]=="Castle" and call(a,"crew")["crew"]==[]
    call(c,"peek",400,peer="Alice")
    call(c,"call",400,peer="Alice")
    call(a,"call",peer="Bob")
    call(a,"call",peer="Bob")
    first, = call(b,"ping")["calls"]
    assert first["name"]=="Alice" and first["player"]=="Alice_MC" and first["count"]==1 and 0<first["left"]<=60
    assert call(a,"ping")["called"]=={"Bob":"waiting"} and call(a,"sync")["calls"]==[] and call(c,"ping")["calls"]==[]
    assert not call(c,"answer",id=first["id"],yes=True)["ok"] and not call(a,"answer",id=first["id"],yes=True)["ok"]
    assert call(b,"answer",id=first["id"],yes=False)["ok"] and call(a,"sync")["called"]=={"Bob":"declined"} and call(b,"sync")["calls"]==[]
    call(a,"call",400,peer="Bob")
    lobby.hushed.clear()
    call(a,"call",peer="Bob")
    second, = call(b,"ping")["calls"]
    assert call(b,"answer",id=second["id"],yes=True)["ok"] and not call(b,"answer",id=second["id"],yes=True)["ok"]
    assert call(a,"ping")["called"]=={"Bob":"accepted"}
    call(b,"lobby",peer="Alice")
    call(a,"call",400,peer="Bob")
    call(b,"out")
    call(a,"call",peer="Bob")
    call(a,"uncall",peer="Bob")
    assert call(b,"ping")["calls"]==[] and call(a,"ping")["called"]=={}
    call(a,"call",peer="Bob")
    for one in lobby.calls.values():
        one["stamp"] -= lobby.ANSWER+1
    assert call(b,"ping")["calls"]==[]
    for status in ("Busy", "Invisible"):
        call(b,"status",status=status,note="")
        call(a,"call",400,peer="Bob")
    call(b,"status",status="Online",note="")
    call(a,"status",status="Invisible",note="")
    call(a,"call",400,peer="Bob")
    assert call(b,"peek",peer="Alice")["lobby"]["kind"]==""
    call(a,"status",status="Online",note="")
    # Pictures of both kinds, and nothing else.
    import base64
    room = call(a,"ping")["picture"]
    for head, good in ((b"\xff\xd8\xff", True), (b"\x89PNG\r\n\x1a\n", True), (b"GIF89a", False)):
        icon = base64.b64encode(head.ljust(room//4*3, b"x")).decode()
        call(a,"place",**(game | dict(icon=icon)))
        assert (call(b,"peek",peer="Alice")["lobby"]["icon"]==icon)==good
    call(a,"place",**(game | dict(icon=base64.b64encode(b"\xff\xd8\xff".ljust(room, b"x")).decode())))
    assert call(b,"peek",peer="Alice")["lobby"]["icon"]==""
    print("PASS invitations, places without a visit, pictures")


def session_check():
    """A sign-in lasts as long as the game is used, and ends after half a year without it."""
    token, now = secrets.token_urlsafe(), int(time.time())
    def ends():
        with closing(sqlite3.connect(DB)) as db:
            return db.execute("SELECT expires FROM sessions WHERE digest=?", (digest(token),)).fetchone()[0]
    with closing(sqlite3.connect(DB)) as db, db:
        # As the first version of the service has left it.
        db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(token),"longlived",now+3600))
    call(token,"sync")
    assert ends() >= now+LIFE
    for days in (170, 340, 510):
        with patch("app.time.time", return_value=now+days*DAY):
            call(token,"sync")
    with patch("app.time.time", return_value=now+510*DAY+LIFE+1):
        call(token,"sync",401)
    print("PASS long sign-in")


def main():
    auth_check()
    session_check()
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
    graffiti_check(a, b, c)
    marker_check(a, b, c)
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
    presence_check(a,b)
    lobby_check(a,b,c)
    looks_check(a,b,c)
    call_check(a,b,c)
    scene_check(["Scene_1", "Scene_2", "Scene_3"])
    crew_check(["Host_1", "Guest_1", "Guest_2", "Guest_3", "Guest_4", "Guest_5", "Guest_6"])
    capes_check(a,b,c)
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
