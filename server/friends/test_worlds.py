"""The lobby and the way into a world. Needs nothing but Python."""
import base64
import os
import socket
import threading
import time
from unittest.mock import patch

os.environ["WORLDS_PORT"] = "18574"
import lobby
import worlds

GAME = dict(kind="world", title="Моя хата", address="", version="26.3", player="Host_1", skin="ab"*32, slim=True, count=1, most=8,
            icon=base64.b64encode(b"\xff\xd8\xff"+b"1"*200).decode())


class Side:
    """One game, with the smallest WebSocket that does the job."""
    def __init__(self, ticket, extra=""):
        self.wire = socket.create_connection(("127.0.0.1", worlds.PORT), 5)
        self.wire.sendall((f"GET /world HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"
                           f"Sec-WebSocket-Version: 13\r\n{extra}Authorization: Bearer {ticket}\r\n\r\n").encode())
        self.file = self.wire.makefile("rb")
        self.code = int(self.file.readline().split()[1])
        self.pings = 0
        self.head = b""
        while (line := self.file.readline()) != b"\r\n":
            self.head += line

    def send(self, data, code=2):
        mask, size = os.urandom(4), len(data)
        head = bytes((128 | code, 128 | (size if size < 126 else 126 if size < 65536 else 127)))
        head += b"" if size < 126 else size.to_bytes(2 if size < 65536 else 8, "big")
        key = (mask*(size//4+1))[:size]
        self.wire.sendall(head+mask+bytes(a ^ b for a, b in zip(data, key)))

    def read(self):
        first, size = self.file.read(2)
        if size > 125:
            size = int.from_bytes(self.file.read(2 if size == 126 else 8), "big")
        if first & 15 == 9:
            self.pings += 1
            return self.read()
        return first & 15, self.file.read(size)


def relay_check():
    worlds.BEAT = .2
    worlds.start()
    time.sleep(.3)
    host, guest = worlds.door()
    assert Side("wrong").code == 403
    a = Side(host)
    assert a.code == 101 and b"s3pPLMBiTxaQ9kYGzzhZRbK+xOo=" in a.head
    a.send(b"early")
    b = Side(guest)
    assert Side(guest).code == 403
    assert b.read() == (2, b"early")
    for size in (1, 125, 126, 65535, 65536, 300000):
        data = os.urandom(size)
        b.send(data)
        assert a.read() == (2, data)
    a.send(b"hi", 9)
    assert a.read() == (10, b"hi")
    # Neither side is silent for long, even when the games have nothing to say.
    time.sleep(worlds.BEAT*4)
    a.send(b"still here")
    b.send(b"me too")
    assert b.read() == (2, b"still here") and a.read() == (2, b"me too") and a.pings > 2 and b.pings > 2
    # Much at once in both directions, with a reader that is slow.
    total, block = 24 << 20, os.urandom(1 << 16)
    got = [0, 0]
    def drain(side, i):
        time.sleep(.5)
        while got[i] < total:
            got[i] += len(side.read()[1])
    readers = [threading.Thread(target=drain, args=(s, i)) for i, s in enumerate((a, b))]
    key = bytes(4)
    packed = bytes((130, 255))+len(block).to_bytes(8, "big")+key+block
    def fill(side):
        for _ in range(total//len(block)):
            side.wire.sendall(packed)
    writers = [threading.Thread(target=fill, args=(s,)) for s in (a, b)]
    begin = time.monotonic()
    for t in readers+writers:
        t.start()
    for t in readers+writers:
        t.join(30)
    assert got == [total, total]
    a.wire.close()
    a.file.close()
    assert b.read()[0] == 8
    time.sleep(.1)
    assert not worlds.doors
    # Without a mask or with a giant frame the visit ends.
    host, guest = worlds.door()
    a, b = Side(host), Side(guest)
    a.wire.sendall(bytes((130, 255))+(1 << 40).to_bytes(8, "big"))
    assert b.read()[0] == 8
    # Tickets that nobody uses do not stay.
    for _ in range(worlds.MOST):
        assert worlds.door()
    assert not worlds.door()
    with patch("worlds.time.monotonic", return_value=time.monotonic()+worlds.WAIT+1):
        assert worlds.door()
    worlds.doors.clear()
    print(f"PASS relay, {2*total/(time.monotonic()-begin)/1e6:.0f} MB/s")


class Lasting:
    """A game that comes back. Loses its connection whenever it is told to."""
    def __init__(self, ticket):
        self.ticket, self.out, self.done, self.got, self.lock = ticket, b"", 0, b"", threading.Lock()
        self.side, self.over, self.times = None, False, 0
        self.dial()

    def dial(self):
        side = Side(self.ticket, "Sec-WebSocket-Protocol: nova.2\r\n")
        assert side.code == 101 and b"nova.2" in side.head
        self.times += 1
        side.send(b"\2"+len(self.got).to_bytes(8, "big"))
        threading.Thread(target=self.listen, args=(side,), daemon=True).start()

    def listen(self, side):
        try:
            while True:
                code, data = side.read()
                if code == 8:
                    self.over = True
                    return
                with self.lock:
                    if data[0] == 0:
                        self.got += data[1:]
                        side.send(b"\1"+len(self.got).to_bytes(8, "big"))
                    elif data[0] == 1:
                        self.done = max(self.done, int.from_bytes(data[1:], "big"))
                    else:
                        there = int.from_bytes(data[1:], "big")
                        assert self.done <= there <= len(self.out)
                        self.side = side
                        for i in range(there, len(self.out), 60000):
                            side.send(b"\0"+self.out[i:i+60000])
        except (OSError, ValueError, TypeError):
            pass

    def put(self, data):
        while len(self.out)-self.done > worlds.WINDOW//2:
            time.sleep(.005)
        with self.lock:
            self.out += data
            try:
                self.side and self.side.send(b"\0"+data)
            except OSError:
                pass

    def cut(self):
        with self.lock:
            side, self.side = self.side, None
        side.wire.shutdown(socket.SHUT_RDWR)
        self.dial()


def until(what, limit=20):
    end = time.monotonic()+limit
    while not what():
        assert time.monotonic() < end, "too late"
        time.sleep(.01)


def return_check():
    host, guest = worlds.door()
    a, b = Lasting(host), Lasting(guest)
    until(lambda: a.side and b.side)
    parts = [[os.urandom(1+i*733 % 50000) for i in range(150)] for _ in range(2)]
    def fill(game, mine):
        for i, part in enumerate(parts[mine]):
            game.put(part)
            if i % 40 == 20+mine*7:
                game.cut()
    writers = [threading.Thread(target=fill, args=(g, i)) for i, g in enumerate((a, b))]
    for t in writers:
        t.start()
    for t in writers:
        t.join(40)
    want = [b"".join(p) for p in parts]
    until(lambda: a.done == len(want[0]) and b.done == len(want[1]))
    assert a.got == want[1] and b.got == want[0] and a.times > 3 and b.times > 3
    # Goodbye ends the visit at once, and the tickets with it.
    a.side.send(b"", 8)
    until(lambda: b.over)
    assert not worlds.living and Side(host, "Sec-WebSocket-Protocol: nova.2\r\n").code == 403
    # A game that does not come back.
    with patch("worlds.GRACE", .5):
        host, guest = worlds.door()
        a, b = Lasting(host), Lasting(guest)
        until(lambda: a.side and b.side)
        a.side.wire.shutdown(socket.SHUT_RDWR)
        until(lambda: b.over, 3)
    # The wait for the first loss does not end a visit during the second one.
    with patch("worlds.GRACE", 1):
        host, guest = worlds.door()
        a, b = Lasting(host), Lasting(guest)
        until(lambda: a.side and b.side)
        a.cut()
        time.sleep(.7)
        a.side.wire.shutdown(socket.SHUT_RDWR)
        time.sleep(.6)
        a.dial()
        a.put(b"twice")
        until(lambda: b.got == b"twice")
        a.side.send(b"", 8)
        until(lambda: b.over)
    # One that is silent, as if the network had swallowed the connection, may come back too.
    with patch("worlds.LOST", .5):
        host, guest = worlds.door()
        a, b = Lasting(host), Lasting(guest)
        until(lambda: a.side and b.side)
        time.sleep(1.2)
        a.cut()
        b.cut()
        until(lambda: a.side and b.side)
        a.put(b"back")
        until(lambda: b.got == b"back")
        a.side.send(b"", 8)
        until(lambda: b.over)
    # Together with a game from before.
    host, guest = worlds.door()
    a, b = Lasting(host), Side(guest)
    until(lambda: a.side)
    a.put(b"one")
    a.cut()
    until(lambda: a.side)
    a.put(b"two")
    assert b.read()[1]+b.read()[1] == b"onetwo"
    b.send(b"three")
    until(lambda: a.got == b"three")
    b.send(b"last words")
    b.send(b"", 8)
    until(lambda: a.over)
    assert a.got == b"threelast words" and not worlds.living
    print("PASS coming back")


def lobby_check():
    assert lobby.place(1, GAME | dict(kind="other")) is None and lobby.place(1, GAME | dict(player="bad name")) is None
    assert lobby.place(1, GAME | dict(title="two\nlines")) is None
    first = lobby.place(1, GAME)
    assert first == lobby.mark(1) == lobby.place(1, GAME) and first != lobby.place(1, GAME | dict(count=2))
    assert lobby.game(1)["shown"]["icon"] == GAME["icon"]
    lobby.place(1, GAME | dict(icon="a"*6000, address="play.example.net"))
    assert lobby.game(1)["shown"]["icon"] == "" and lobby.summary(1) == ("world", "")
    lobby.place(1, GAME)

    assert isinstance(lobby.knock(5, 2, "Bob", dict(player="Guest")), str)
    asked = lobby.knock(1, 2, "Bob", dict(player="Guest", offline=True))
    waiting = lobby.knocks(1)
    assert len(waiting) == 1 and waiting[0]["name"] == "Bob" and waiting[0]["offline"] and not lobby.knocks(2)
    assert lobby.visit(asked["id"], 3)["state"] == "gone" and lobby.visit(asked["id"], 2)["state"] == "waiting"
    assert lobby.reply(asked["id"], 2, True, "")["state"] == "gone"
    ticket = lobby.reply(asked["id"], 1, True, "")["ticket"]
    answer = lobby.visit(asked["id"], 2)
    assert answer["state"] == "approved" and answer["ticket"] != ticket and worlds.doors[answer["ticket"]] is worlds.doors[ticket]
    assert lobby.visit(asked["id"], 2)["state"] == "gone" and not lobby.knocks(1)

    asked = lobby.knock(1, 2, "Bob", dict(player="Guest"))
    lobby.reply(asked["id"], 1, False, "")
    assert lobby.visit(asked["id"], 2)["state"] == "declined" and isinstance(lobby.knock(1, 2, "Bob", dict(player="Guest")), str)
    assert isinstance(lobby.knock(1, 3, "Eve", dict(player="Other")), dict)
    now = time.monotonic()
    with patch("lobby.time.monotonic", return_value=now+lobby.GUEST+1):
        assert not lobby.knocks(1)
    with patch("lobby.time.monotonic", return_value=now+lobby.AGAIN+1):
        asked = lobby.knock(1, 2, "Bob", dict(player="Guest"))
        assert lobby.reply(asked["id"], 1, True, "play.example.net")["state"] == "approved"
        assert lobby.visit(asked["id"], 2)["address"] == "play.example.net"
    with patch("lobby.time.monotonic", return_value=now+lobby.SILENCE+1):
        assert lobby.summary(1) == ("", "")
    lobby.forget(1)
    assert lobby.mark(1) == ""
    print("PASS lobby")


if __name__ == "__main__":
    lobby_check()
    worlds.doors.clear()
    relay_check()
    return_check()
