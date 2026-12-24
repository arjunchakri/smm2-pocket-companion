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



OCW_BASE_URL = "https://server.opencourse.world"
OCW_CACHE_SECONDS = 180
_ocw_cache = {"at": 0, "courses": []}


def _ocw_latest_courses(count=20):
    """Public OpenCourse World catalogue; independent of TGRCode/MariOver."""
    import time
    now = time.time()
    if _ocw_cache["courses"] and now - _ocw_cache["at"] < OCW_CACHE_SECONDS:
        return _ocw_cache["courses"][:count]
    url = OCW_BASE_URL + "/api/latest/courses?size=100&offset=0"
    request = urllib.request.Request(url, headers={"User-Agent": "SMM2PocketCompanion/0.3"})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            rows = json.loads(response.read().decode("utf-8"))
    except Exception as exc:
        raise RuntimeError("OpenCourse World latest-course feed is unavailable: " + str(exc))
    if not isinstance(rows, list):
        raise RuntimeError("OpenCourse World returned an unexpected course-list format.")

    courses = []
    for row in rows:
        if not isinstance(row, dict) or row.get("deleted") or not row.get("endless"):
            continue
        code = row.get("id")
        if not isinstance(code, str) or len(code.replace("-", "")) != 9:
            continue
        clears = int(row.get("clears") or 0)
        attempts = int(row.get("tries") or 0)
        rate = (100.0 * clears / attempts) if attempts else 0.0
        if attempts < 20:
            difficulty = "Unrated"
        elif rate >= 34:
            difficulty = "Easy"
        elif rate >= 12:
            difficulty = "Normal"
        elif rate >= 3:
            difficulty = "Expert"
        else:
            difficulty = "Super Expert"
        owner = row.get("owner") or {}
        courses.append({
            "course_id": code.replace("-", "").upper(),
            "name": row.get("title") or "Untitled course",
            "description": row.get("description") or "",
            "uploader": {"name": owner.get("username") or "OpenCourse World"},
            "game_style_name": row.get("style") or "SMM2",
            "theme_name": row.get("theme") or "Course",
            "difficulty_name": difficulty,
            "clear_rate_pretty": ("%.2f%%" % rate) if attempts else "Unrated",
            "clears": clears,
            "attempts": attempts,
            "likes": int(row.get("likes") or 0),
            "plays": int(row.get("plays") or 0),
            "uploaded": row.get("created"),
            "_source": "OpenCourse World",
            "_data_id": row.get("data_id"),
        })
    _ocw_cache["at"] = now
    _ocw_cache["courses"] = courses
    return courses[:count]


def _list_courses_with_fallback(payload):
    mode = payload.get("mode", "popular")
    difficulty = payload.get("difficulty", "e")
    endpoint = {"endless": "search_endless_mode", "new": "search_new"}.get(mode, "search_popular")
    count = max(1, min(int(payload.get("count", 20)), 50))
    try:
        return {"courses": _course_list(endpoint, count, difficulty), "source": "TGRCode"}
    except Exception as primary_error:
        try:
            courses = _ocw_latest_courses(min(count, 50))
            if not courses:
                raise RuntimeError("OpenCourse World returned no currently listed Endless courses.")
            return {
                "courses": courses,
                "source": "OpenCourse World",
                "notice": (
                    "TGRCode is unavailable. Showing OpenCourse World's latest public courses; "
                    "this feed does not provide the same Popular/Endless rankings or difficulty filters."
                ),
            }
        except Exception as fallback_error:
            raise RuntimeError(
                str(primary_error) + " OpenCourse World fallback also failed: " + str(fallback_error)
            )


def list_courses(payload):
    return _list_courses_with_fallback(payload)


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
