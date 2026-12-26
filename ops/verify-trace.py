"""Verify that one synthetic checkout trace includes its asynchronous delivery."""

import json
import sys
import time
from urllib.error import URLError
from urllib.request import urlopen

trace_id = sys.argv[1]
required_operations = {"orderflow.outbox.publish", "orderflow.notifications.consume"}
seen_operations = set()

for _ in range(20):
    try:
        with urlopen(f"http://127.0.0.1:16686/api/traces/{trace_id}", timeout=2) as response:
            traces = json.load(response)["data"]
    except URLError:
        time.sleep(1)
        continue

    spans = [span for trace in traces for span in trace["spans"]]
    seen_operations.update(span["operationName"] for span in spans)
    if required_operations <= seen_operations and any(
        span["operationName"] not in required_operations and "orders" in span["operationName"]
        for span in spans
    ):
        print("One checkout trace contains the HTTP request, outbox publication and notification delivery.")
        break
    time.sleep(1)
else:
    sys.exit(f"Incomplete checkout trace. Operations found: {sorted(seen_operations)}")
