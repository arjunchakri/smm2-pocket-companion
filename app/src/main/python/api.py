"""Android-facing adapter for the public TGRCode SMM2 API."""
import json
import urllib.error
import urllib.parse
import urllib.request

BASE_URL = "https://tgrcode.com/mm2"
USER_AGENT = "curl/8.7.1"


def _get(path, params=None):
    query = urllib.parse.urlencode(params or {})
    url = BASE_URL + path + (("?" + query) if query else "")
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        if exc.code in (502, 503, 504):
            raise RuntimeError(
                "Course World is temporarily unavailable (HTTP %d). "
                "The MariOver service is returning a gateway error. "
                "Previously loaded courses may still be available offline." % exc.code
            )
        try:
            detail = exc.read().decode("utf-8")
        except Exception:
            detail = str(exc)
        raise RuntimeError("TGRCode API error (HTTP %d): %s" % (exc.code, detail[:240]))
    except urllib.error.URLError as exc:
        raise RuntimeError("Could not reach Course World: " + str(exc.reason))
    except json.JSONDecodeError:
        raise RuntimeError("Course World returned an unreadable response.")


def _normalize_id(value):
    normalized = "".join(ch for ch in value.strip().upper() if ch not in "-_ ")
    if len(normalized) != 9 or not normalized.isalnum():
        raise ValueError("Enter a valid 9-character ID.")
    return normalized


def _course_list(endpoint, count=20, difficulty="e"):
    params = {"count": max(1, min(int(count), 50))}
    if endpoint != "search_new":
        params["difficulty"] = difficulty
    result = _get("/" + endpoint, params)
    return result.get("courses", [])


def list_courses(payload):
    mode = payload.get("mode", "popular")
    difficulty = payload.get("difficulty", "e")
    endpoint = {"endless": "search_endless_mode", "new": "search_new"}.get(mode, "search_popular")
    return {"courses": _course_list(endpoint, payload.get("count", 20), difficulty)}


def search_course(payload):
    course_id = _normalize_id(payload.get("courseId", ""))
    return {"course": _get("/level_info/" + course_id)}


def search_maker(payload):
    maker_id = _normalize_id(payload.get("makerId", ""))
    return {"maker": _get("/user_info/" + maker_id)}


def maker_courses(payload):
    maker_id = _normalize_id(payload.get("makerId", ""))
    result = _get("/get_posted/" + maker_id)
    return {"courses": result.get("courses", [])}


def dispatch(action, payload_json):
    try:
        payload = json.loads(payload_json or "{}")
        actions = {
            "listCourses": list_courses,
            "searchCourse": search_course,
            "searchMaker": search_maker,
            "makerCourses": maker_courses,
        }
        if action not in actions:
            raise ValueError("Unsupported action: " + str(action))
        return json.dumps({"ok": True, "data": actions[action](payload)})
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})
