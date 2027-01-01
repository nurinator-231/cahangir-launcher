"""A pretend Telegram for the walk: speaks TDLib's JSON over a socket, and refuses any request or field that is not in the library's own list (td_api.tl)."""
import json, re, socket, sys, threading
SCHEMA = {}
for l in open(sys.argv[1]):
    m = re.match(r"^(\w+) ?(.*?) ?= \w+;", l)
    if m: SCHEMA[m[1]] = dict(f.split(":", 1) for f in m[2].split() if ":" in f)
state = {"at": "WaitPhoneNumber", "scheduled": {}, "n": 100}
def log(*a): print(*a, flush=True)
def check(o, where=""):
    t = o.get("@type"); assert t in SCHEMA, f"no such thing: {t}"
    for k, v in o.items():
        if k.startswith("@"): continue
        want = SCHEMA[t].get(k); assert want, f"{t} has no {k}"
        if want in ("int32", "int53"): assert type(v) is int, f"{t}.{k} must be a number"
        elif want == "Bool": assert type(v) is bool, f"{t}.{k} must be a Bool"
        elif want in ("string", "bytes"): assert type(v) is str, f"{t}.{k} must be a string"
        elif want.startswith("vector"): assert type(v) is list, f"{t}.{k} must be a list"
        else: check(v, t)
def serve(c):
    f = c.makefile("rw"); started = [False]; open_ = [False]
    def out(o, q=None):
        if q and "@extra" in q: o = {**o, "@extra": q["@extra"]}
        f.write(json.dumps(o) + "\n"); f.flush()
    def auth(s, **k): out({"@type": "updateAuthorizationState", "authorization_state": {"@type": "authorizationState" + s, **k}})
    def now():
        a = state["at"]
        if a == "WaitCode": auth(a, code_info={"@type": "authenticationCodeInfo", "type": {"@type": "authenticationCodeTypeTelegramMessage", "length": 5}})
        elif a == "WaitPassword": auth(a, password_hint="it")
        else: auth(a)
    for line in f:
        q = json.loads(line); t = q["@type"]
        try: check(q)
        except AssertionError as e: log("BAD", e, line.strip()); out({"@type": "error", "code": 400, "message": str(e)}, q); continue
        if t not in ("setLogVerbosityLevel", "getOption"): log(re.sub(r'"(password|code|api_hash|database_encryption_key)": ?"[^"]*"', r'"\1":"…"', line.strip()))
        ok = {"@type": "ok"}; err = lambda m, c=400: out({"@type": "error", "code": c, "message": m}, q)
        if not started[0]: started[0] = True; auth("WaitTdlibParameters")
        if t == "setTdlibParameters": out(ok, q); now()
        elif t == "setAuthenticationPhoneNumber":
            if q["phone_number"] != "+994501110000": err("PHONE_NUMBER_INVALID")
            else: out(ok, q); state["at"] = "WaitCode"; now()
        elif t == "checkAuthenticationCode":
            if q["code"] != "12345": err("PHONE_CODE_INVALID")
            else: out(ok, q); state["at"] = "WaitPassword"; now()
        elif t == "checkAuthenticationPassword":
            if q["password"] != "sirli": err("PASSWORD_HASH_INVALID")
            else: out(ok, q); state["at"] = "Ready"; now()
        elif t == "getMe": out({"@type": "user", "id": 1, "first_name": "Sinaq", "last_name": "Adam"}, q)
        elif t == "searchUserByPhoneNumber": out({"@type": "user", "id": 7002, "first_name": "Camal"}, q) if q["phone_number"] == "+994502223344" else err("Not Found", 404)
        elif t == "createPrivateChat": out({"@type": "chat", "id": q["user_id"]}, q)
        elif t == "sendMessage":
            text = q["input_message_content"]["text"]["text"]; at = (q.get("options") or {}).get("scheduling_state"); state["n"] += 1; old = state["n"]; new = old + 1000
            out({"@type": "message", "id": old, "chat_id": q["chat_id"]}, q); m = {"@type": "message", "id": new, "chat_id": q["chat_id"], "content": {"@type": "messageText", "text": {"@type": "formattedText", "text": text}}}
            if at: state["scheduled"][new] = m; log("SCHEDULED", at["send_date"], text)
            else: log("SENT", q["chat_id"], text)
            out({"@type": "updateMessageSendSucceeded", "message": m, "old_message_id": old})
        elif t == "getChatScheduledMessages": out({"@type": "messages", "messages": list(state["scheduled"].values())}, q)
        elif t == "deleteMessages": [state["scheduled"].pop(i, None) for i in q["message_ids"]]; log("DELETED", q["message_ids"], "left", len(state["scheduled"])); out(ok, q)
        elif t == "close": out(ok, q); auth("Closed"); break
        else: out(ok, q)
    c.close()
s = socket.create_server(("127.0.0.1", 7788)); log("ready")
while True: threading.Thread(target=serve, args=(s.accept()[0],), daemon=True).start()
