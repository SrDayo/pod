"""Send Pod's messages to the truck's head unit.

Pod (on the PC) -> Tailscale -> Pod Link app (phone) -> truck Wi-Fi -> Pod app (head unit)

Setup: open Pod Link on your phone and copy its two lines into environment
variables on the PC (or a .env file Pod already loads):

    POD_TRUCK_URL=http://100.x.y.z:8787
    POD_TRUCK_KEY=...

Use from Pod's code:

    from pod_truck import send_to_truck
    if not send_to_truck("New email", "From Mom: call me when you can"):
        ...  # truck not reachable: fall back to calling the phone

Test from a terminal:

    python pod_truck.py "Hey" "Testing the truck"
"""

import json
import os
import sys
import urllib.error
import urllib.request

DEFAULT_TIMEOUT = 45  # the phone may need ~30 s to connect to the truck's Wi-Fi


def _config():
    url = os.environ.get("POD_TRUCK_URL", "").rstrip("/")
    key = os.environ.get("POD_TRUCK_KEY", "")
    if not url or not key:
        raise RuntimeError("Set POD_TRUCK_URL and POD_TRUCK_KEY (copy them from the Pod Link app).")
    return url, key


def _call(path, payload=None, timeout=DEFAULT_TIMEOUT):
    url, key = _config()
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url + path, data=data, method="POST" if data else "GET",
                                 headers={"X-Pod-Token": key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode("utf-8") or "{}")
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read().decode("utf-8") or "{}")
        except ValueError:
            return {"error": "HTTP %d" % e.code}


def send_to_truck(title, text="", timeout=DEFAULT_TIMEOUT):
    """Show a message on the truck screen. Returns True if it got there.

    Returns False (never raises) when the phone or truck can't be reached,
    so Pod can fall back to calling or texting instead.
    """
    try:
        result = _call("/notify", {"title": str(title), "text": str(text)}, timeout)
    except Exception as e:  # phone off, Tailscale down, not configured...
        send_to_truck.last_error = str(e)
        return False
    send_to_truck.last_error = result.get("reason") or result.get("error") or ""
    return bool(result.get("delivered"))


send_to_truck.last_error = ""


def truck_status(timeout=10):
    """What Pod Link says about the truck connection, e.g. {'ok': True, 'truck': 'Connected to truck'}."""
    try:
        return _call("/ping", timeout=timeout)
    except Exception as e:
        return {"ok": False, "error": str(e)}


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(truck_status())
        sys.exit(0)
    ok = send_to_truck(sys.argv[1], " ".join(sys.argv[2:]))
    print("Delivered to the truck." if ok else "Not delivered: " + send_to_truck.last_error)
    sys.exit(0 if ok else 1)
