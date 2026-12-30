"""Run against the local Firestore emulator with --project_id demo-socialindia --port 8787 --rules firestore.rules."""
import base64
import http.client
import json
import time
import uuid

PROJECT = "demo-socialindia"
ROOT = f"projects/{PROJECT}/databases/(default)/documents"
prefix = uuid.uuid4().hex
a, b, c = [prefix + suffix for suffix in "abc"]
checks = 0


def identity(uid):
    # Firestore emulator test identities. No production accounts or network endpoint.
    if uid == "owner":
        return uid
    now = int(time.time())
    claims = dict(sub=uid, user_id=uid, aud=PROJECT, exp=now + 3600, iat=now,
                  iss=f"https://securetoken.google.com/{PROJECT}", firebase={"sign_in_provider": "custom"})
    return ".".join(base64.urlsafe_b64encode(json.dumps(part).encode()).decode().rstrip("=")
                    for part in ({"alg": "none", "typ": "JWT"}, claims)) + "."


def request(uid, path, write=None, expected=200):
    global checks
    conn = http.client.HTTPConnection("127.0.0.1", 8787, timeout=30)
    headers = {"Authorization": "Bearer " + identity(uid), "Content-Type": "application/json"}
    if write is None:
        conn.request("GET", f"/v1/{ROOT}/{path}", headers=headers)
    else:
        conn.request("POST", f"/v1/{ROOT}:commit", json.dumps({"writes": write if isinstance(write, list) else [write]}), headers)
    res = conn.getresponse()
    body = res.read()
    conn.close()
    assert res.status == expected, (path, res.status, expected, body[:500])
    checks += 1


def put(uid, path, fields, expected=200, stamp=None):
    write = {"update": {"name": f"{ROOT}/{path}", "fields": fields}}
    if stamp:
        write["updateTransforms"] = [{"fieldPath": stamp, "setToServerValue": "REQUEST_TIME"}]
    request(uid, path, write, expected)


def string(value):
    return {"stringValue": value}


def members(*uids):
    return {"arrayValue": {"values": [string(uid) for uid in uids]}}


for uid in (a, b, c):
    put("owner", f"users/{uid}", {"uid": string(uid), "closeFriends": members(b)})
for x, y in ((a, b), (b, a), (a, c), (c, a)):
    put("owner", f"users/{x}/following/{y}", {"followingId": string(y)})
pin = f"friendLocations/{a}"
fields = dict(latitude={"doubleValue": 0.0}, longitude={"doubleValue": 0.0}, approximate={"booleanValue": True})
for audience in ("friends", "close_friends", "custom"):
    if audience == "custom":
        put(a, f"users/{a}/mapPrivacy/audience", {"members": members(b)})
        request(c, f"users/{a}/mapPrivacy/audience", expected=403)
    fields["visibility"] = string(audience)
    put(a, pin, fields, stamp="sharedAt")
    request(b, pin)
    request(c, pin, expected=200 if audience == "friends" else 403)
    request(prefix + "stranger", pin, expected=403)
put(b, pin, fields, 403, stamp="sharedAt")
put("owner", pin, dict(fields, sharedAt={"timestampValue": "2020-01-01T00:00:00Z"}))
request(b, pin, expected=403)
dislike = f"users/{a}/commentDislikes/{prefix}/items/demo"
put("owner", f"posts/{prefix}/comments/demo", {"userId": string(b)})
put(a, dislike, {"disliked": {"booleanValue": True}})
request(a, dislike)
request(b, dislike, expected=403)
put(b, dislike, {"disliked": {"booleanValue": True}}, 403)
session = f"users/{a}/security_sessions/demo"
put(a, session, {"uid": string(a), "sessionId": string("demo")})
request(b, session, expected=403)
rating = dict(userId=string(a), callId=string(prefix), rating=string("good"),
              durationSeconds={"integerValue": "5"}, isVideo={"booleanValue": False})
put(a, f"call_feedback/{prefix}", rating, stamp="timestamp")
put(b, f"call_feedback/{prefix}2", rating, 403, stamp="timestamp")
# Exercise combined post/index and comment/private-reaction writes.
post = f"posts/{prefix}"
comment = post + "/comments/demo"
index = f"reposts/{prefix}_{a}"
put(b, post, {"userId": string(b), "visibility": string("PUBLIC")})


def patch(path, changes):
    return {"update": {"name": f"{ROOT}/{path}", "fields": changes},
            "updateMask": {"fieldPaths": list(changes)}}


request(a, post, [patch(post, {"repostedByUserIds": members(a), "repostsCount": {"integerValue": "1"}}),
                  patch(index, {"userId": string(a), "repostedByUid": string(a)})])
request(b, index)
request(a, post, [patch(post, {"repostedByUserIds": members(), "repostsCount": {"integerValue": "0"}}),
                  {"delete": f"{ROOT}/{index}"}])
request(b, index, expected=404)
request(a, comment, [patch(comment, {"likedBy": members(a)}), {"delete": f"{ROOT}/{dislike}"}])
request(a, dislike, expected=404)
request(a, comment, [patch(comment, {"likedBy": members()}),
                     patch(dislike, {"disliked": {"booleanValue": True}})])
request(b, comment, patch(comment, {"text": string("edited"), "isEdited": {"booleanValue": True}}))
request(a, comment, patch(comment, {"text": string("edited by non-author")}), 403)
put("owner", f"users/{a}/blockedUsers/{b}", {"userId": string(b)})
put(a, pin, dict(fields, visibility=string("friends")), stamp="sharedAt")
request(b, pin, expected=403)
print(f"{checks} emulator requests passed, including fixture setup")
