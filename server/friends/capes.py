"""Pictures that players have put on their capes.

A file has the name that comes from its content, so nobody can change the picture of somebody else, and two players with the same flag
share one file. The game that shows a picture checks its size before it is unpacked. Here it is only kept, never opened.
"""
import base64
import binascii
import hashlib
import re
import threading
import time

# The largest file, how many of them a player keeps, and how many new ones they may send in an hour. CapeArt.java has the same size.
MOST, KEEP, HOUR = 480*1024, 3, 30
NAME = re.compile(r"[1-9a-f][0-9a-f]{0,15}")
HEAD = 12

lock = threading.Lock()
sent = {}


def name(data):
    return format((int.from_bytes(hashlib.sha256(data).digest()[:8], "big") >> 2) or 1, "x")


def unpack(value):
    """The bytes of a cape, or None for anything else."""
    if not isinstance(value, str) or len(value) > (MOST+2)//3*4:
        return None
    try:
        data = base64.b64decode(value, validate=True)
    except (binascii.Error, ValueError):
        return None
    good = data[:4] == b"NVC1" and data[HEAD:].startswith((b"\xff\xd8\xff", b"\x89PNG\r\n\x1a\n")) and len(data) <= MOST
    return data if good else None


def often(uid):
    now = time.monotonic()
    with lock:
        for old in [one for one, stamps in sent.items() if now-stamps[-1] > 3600]:
            del sent[old]
        stamps = [stamp for stamp in sent.get(uid, ()) if now-stamp < 3600]
        if len(stamps) >= HOUR:
            return True
        sent[uid] = stamps+[now]
        return False


def keep(run, folder, uid, data, now):
    """Returns the name of the picture and None, or None and a sentence. Without the file it only says whether it is already here."""
    art, folder = data.get("id"), folder / "capes"
    if not isinstance(art, str) or not NAME.fullmatch(art):
        return None, "Invalid picture"
    if "data" not in data:
        if not (folder / art).is_file():
            return "", None
    else:
        image = unpack(data["data"])
        if not image or name(image) != art:
            return None, "Invalid picture"
        if often(uid):
            return None, "Please wait a moment"
        folder.mkdir(exist_ok=True)
        part = folder / (art+".part")
        part.write_bytes(image)
        part.replace(folder / art)
    run("INSERT INTO capes VALUES(?,?,?) ON CONFLICT(owner,art) DO UPDATE SET stamp=excluded.stamp", (uid, art, now))
    for (old,) in [tuple(row) for row in run("SELECT art FROM capes WHERE owner=? ORDER BY stamp DESC,rowid DESC LIMIT -1 OFFSET ?", (uid, KEEP)).fetchall()]:
        run("DELETE FROM capes WHERE owner=? AND art=?", (uid, old))
        if not run("SELECT 1 FROM capes WHERE art=?", (old,)).fetchone():
            (folder / old).unlink(missing_ok=True)
    return art, None


def read(folder, art):
    """The file in Base64, or nothing."""
    if not isinstance(art, str) or not NAME.fullmatch(art):
        return None
    try:
        return base64.b64encode((folder / "capes" / art).read_bytes()).decode()
    except OSError:
        return None