"""The computer's end of core/Wire.kt, for the walk on an emulator (the real one is pc/Server.cs and runs only on Windows). fakepc.py <folder>"""
import hashlib, hmac, json, os, pathlib, socket, struct, sys, threading
from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

PORT, CODE = 22426, "ABCDEFGHJKMNPQRS"
KEY = hashlib.pbkdf2_hmac("sha256", CODE.encode(), b"cahangir-pair-1", 200_000)


class Line:
    def __init__(self, s):
        self.s = s; assert self.full(9) == b"CAHANGIR1"; a, b = self.full(16), os.urandom(16); s.sendall(b)
        make = lambda way: [hmac.digest(KEY, a + b + f"{way}-{x}".encode(), "sha256") for x in ("enc", "mac")] + [0]
        self.out, self.inp = make("pc"), make("phone"); assert self.take() == b"hello"; self.send("hello")
    def full(self, n):
        b = b""
        while len(b) < n:
            x = self.s.recv(n - len(b))
            if not x: raise EOFError
            b += x
        return b
    def sign(self, k, iv, body): n = k[2]; k[2] += 1; return hmac.digest(k[1], struct.pack(">q", n) + iv + body, "sha256")
    def send(self, d):
        d = d.encode() if isinstance(d, str) else d; p = padding.PKCS7(128).padder(); iv = os.urandom(16); e = Cipher(algorithms.AES(self.out[0]), modes.CBC(iv)).encryptor()
        body = e.update(p.update(d) + p.finalize()) + e.finalize(); self.s.sendall(struct.pack(">i", len(body)) + iv + body + self.sign(self.out, iv, body))
    def take(self):
        n = struct.unpack(">i", self.full(4))[0]; iv, body = self.full(16), self.full(n); assert hmac.compare_digest(self.full(32), self.sign(self.inp, iv, body))
        d = Cipher(algorithms.AES(self.inp[0]), modes.CBC(iv)).decryptor(); p = padding.PKCS7(128).unpadder(); return p.update(d.update(body) + d.finalize()) + p.finalize()


def serve(s, folder, outbox):
    try:
        w = Line(s); row = lambda p, sure=False: {"id": str(p), "name": p.name, "size": p.stat().st_size, "place": p.parent.name, "sure": sure}
        while True:
            q = json.loads(w.take()); do = q["do"]
            if do == "hello": w.send(json.dumps({"name": "SINAQ-PC", "ips": ["10.0.2.2"], "outbox": len(outbox)}))
            elif do == "find": f = [p for p in folder.iterdir() if q["q"].lower()[:5] in p.name.lower()]; w.send(json.dumps({"files": [row(p, len(f) == 1) for p in f]}))
            elif do == "order": print("ORDER", q["what"], q["arg"], flush=True); w.send(json.dumps({"ok": "Oldu: " + q["what"]}))
            elif do == "outbox": w.send(json.dumps({"files": [row(p) for p in outbox]}))
            elif do == "get":
                p = pathlib.Path(q["id"]); d = p.read_bytes(); w.send(json.dumps({"size": len(d)})); [w.send(d[i:i + 262144]) for i in range(0, len(d), 262144)]; w.send(b""); outbox[:] = [x for x in outbox if x != p]
            elif do == "put":
                w.send("ok"); got = b""
                while x := w.take(): got += x
                (folder / "from-phone").write_bytes(got); print("PUT", q["name"], len(got), flush=True); w.send(json.dumps({"place": "E:\\CAHANGIR\\Telefondan\\" + q["name"]}))
    except (EOFError, ConnectionError): pass


if __name__ == "__main__":
    folder = pathlib.Path(sys.argv[1]); outbox = [folder / "gonder.txt"]
    l = socket.create_server(("0.0.0.0", PORT))
    while True: threading.Thread(target=serve, args=(l.accept()[0], folder, outbox), daemon=True).start()
