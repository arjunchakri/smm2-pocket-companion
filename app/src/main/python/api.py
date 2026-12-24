"""Multi-source adapter for SMM2 course feeds."""
import json, time, urllib.error, urllib.parse, urllib.request

BASE_URL = "https://tgrcode.com/mm2"
OCW_BASE_URL = "https://server.opencourse.world"
USER_AGENT = "SMM2-Pocket-Companion/0.3 (+https://github.com/arjunchakri/smm2-pocket-companion)"
_OCW_LAST_REQUEST = 0.0
_SMM2_ALPHABET = "0123456789BCDFGHJKLMNPQRSTVWXY"
_SMM2_XOR_KEY = 0x1680E07C


def _get(path, params=None):
    query = urllib.parse.urlencode(params or {})
    request = urllib.request.Request(BASE_URL + path + (("?" + query) if query else ""), headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        if exc.code in (502, 503, 504):
            raise RuntimeError("TGRCode is temporarily unavailable (HTTP %d). Previously loaded courses may be available offline." % exc.code)
        raise RuntimeError("TGRCode API error (HTTP %d)." % exc.code)
    except urllib.error.URLError as exc:
        raise RuntimeError("Could not reach TGRCode: " + str(exc.reason))
    except json.JSONDecodeError:
        raise RuntimeError("TGRCode returned an unreadable response.")


def _normalize_id(value):
    normalized = "".join(ch for ch in value.strip().upper() if ch not in "-_ ")
    if len(normalized) != 9 or not normalized.isalnum():
        raise ValueError("Enter a valid 9-character ID.")
    return normalized


def _smm2_data_id(code):
    s = _normalize_id(code)
    if any(ch not in _SMM2_ALPHABET for ch in s):
        raise ValueError("Invalid SMM2 course code.")
    n = 0
    for ch in reversed(s):
        n = n * 30 + _SMM2_ALPHABET.index(ch)
    low, one = n & 0xFFF, (n >> 12) & 1
    maker, mid = bool((n >> 13) & 1), (n >> 14) & 0xFFFFF
    check, eight = (n >> 34) & 0x3F, (n >> 40) & 0xF
    data_id = ((low << 20) | mid) ^ _SMM2_XOR_KEY
    if one != 1 or eight != 8 or check != (data_id - 31) % 64:
        raise ValueError("Invalid SMM2 course code.")
    return data_id, maker


def _ocw_courses(count=20, offset=0):
    global _OCW_LAST_REQUEST
    count, offset = max(1, min(int(count), 100)), max(0, int(offset))
    wait = 3.0 - (time.monotonic() - _OCW_LAST_REQUEST)
    if wait > 0:
        time.sleep(wait)
    url = OCW_BASE_URL + "/api/latest/courses?" + urllib.parse.urlencode({"size": count, "offset": offset})
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    _OCW_LAST_REQUEST = time.monotonic()
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            rows = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        retry = exc.headers.get("Retry-After") if exc.headers else None
        raise RuntimeError("OpenCourse World returned HTTP %d%s." % (exc.code, ("; retry after "+retry+" seconds") if retry else ""))
    except urllib.error.URLError as exc:
        raise RuntimeError("Could not reach OpenCourse World: " + str(exc.reason))
    except json.JSONDecodeError:
        raise RuntimeError("OpenCourse World returned an unreadable course list.")
    if not isinstance(rows, list):
        raise RuntimeError("OpenCourse World returned an unexpected course-list format.")
    result = []
    for row in rows:
        if not isinstance(row, dict) or row.get("deleted") or not row.get("endless"):
            continue
        code = row.get("id")
        if not isinstance(code, str):
            continue
        try:
            data_id, is_maker = _smm2_data_id(code)
        except ValueError:
            continue
        if is_maker or data_id < 1_000_000_000:
            continue
        owner = row.get("owner") if isinstance(row.get("owner"), dict) else {}
        tries, clears = int(row.get("tries") or 0), int(row.get("clears") or 0)
        course = {
            "course_id": _normalize_id(code), "data_id": data_id,
            "name": row.get("title") or "Untitled course",
            "description": row.get("description") or "",
            "uploader": {"name": owner.get("username") or "Unknown maker",
                         "code": str(row.get("owner_id") or "").replace("-", "")},
            "game_style_name": row.get("style") or "SMM2",
            "theme_name": row.get("theme") or "Course",
            "clears": clears, "attempts": tries,
            "plays": int(row.get("plays") or 0), "likes": int(row.get("likes") or 0),
            "boos": int(row.get("boos") or 0), "source": "OpenCourse World"
        }
        if tries:
            course["clear_rate_pretty"] = "%.2f%%" % (100.0 * clears / tries)
        result.append(course)
    return result


def _course_list(endpoint, count=20, difficulty="e"):
    params = {"count": max(1, min(int(count), 50))}
    if endpoint != "search_new":
        params["difficulty"] = difficulty
    return _get("/" + endpoint, params).get("courses", [])


def list_courses(payload):
    mode, difficulty = payload.get("mode", "popular"), payload.get("difficulty", "e")
    if mode == "ocw":
        return {"courses": _ocw_courses(payload.get("count", 20), payload.get("offset", 0)), "source": "OpenCourse World"}
    endpoint = {"endless": "search_endless_mode", "new": "search_new"}.get(mode, "search_popular")
    try:
        courses = _course_list(endpoint, payload.get("count", 20), difficulty)
        return {"courses": courses, "source": "TGRCode"}
    except Exception as tgr_error:
        # TGRCode may return Cloudflare 502 while the independent OCW feed is healthy.
        # OCW currently exposes a latest-course feed, not equivalent Popular/New/Endless rankings.
        try:
            courses = _ocw_courses(payload.get("count", 20), payload.get("offset", 0))
        except Exception as ocw_error:
            raise RuntimeError("TGRCode failed (%s). OpenCourse World fallback also failed (%s)." %
                               (str(tgr_error), str(ocw_error)))
        return {
            "courses": courses,
            "source": "OpenCourse World",
            "notice": ("TGRCode is unavailable. Showing the latest OpenCourse World courses "
                       "(not the selected %s ranking or difficulty filter)." % mode)
        }


def search_course(payload):
    return {"course": _get("/level_info/" + _normalize_id(payload.get("courseId", "")))}


def search_maker(payload):
    return {"maker": _get("/user_info/" + _normalize_id(payload.get("makerId", "")))}


def maker_courses(payload):
    result = _get("/get_posted/" + _normalize_id(payload.get("makerId", "")))
    return {"courses": result.get("courses", [])}


def dispatch(action, payload_json):
    try:
        payload = json.loads(payload_json or "{}")
        actions = {"listCourses": list_courses, "searchCourse": search_course,
                   "searchMaker": search_maker, "makerCourses": maker_courses}
        if action not in actions:
            raise ValueError("Unsupported action: " + str(action))
        return json.dumps({"ok": True, "data": actions[action](payload)})
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})
