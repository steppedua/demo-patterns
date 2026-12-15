#!/usr/bin/env python3
"""Run curl scenarios against the app; requires curl and an empty pending outbox."""
import argparse
import json
import subprocess
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://localhost:8080")
    args = parser.parse_args()

    def request(path, method="GET", expected=200, json_response=True):
        print(f"curl {method} {path}", flush=True)
        response = subprocess.run(
            [
                "curl", "--silent", "--show-error",
                "--connect-timeout", "3", "--max-time", "20",
                "--request", method, "--write-out", "\n%{http_code}",
                args.base_url.rstrip("/") + path,
            ],
            capture_output=True,
            text=True,
        )
        if response.returncode:
            parser.exit(1, f"STOP: {response.stderr.strip()}\n")
        body, status = response.stdout.rsplit("\n", 1)
        print(f"HTTP {status}: " + (body if json_response else "\n".join(
            line for line in body.splitlines() if line.startswith("demo_stock_"))), flush=True)
        assert int(status) == expected, (path, status, body)
        return json.loads(body) if json_response else body

    def post(path, expected=200):
        return request(path, "POST", expected)

    def state():
        return request("/api/demo/outbox")

    initial = state()
    assert initial["pending"] == 0, "Pending outbox is not empty; finish the demo before smoke test"
    post("/api/demo/orders?failBeforeCommit=true", 503)
    rolled_back = state()
    assert rolled_back["orders"] == initial["orders"]
    assert rolled_back["pending"] == 0
    print("PASS: rollback leaves neither order nor outbox event")

    created = post("/api/demo/orders", 201)
    assert created["orderId"]
    staged = state()
    assert staged["orders"] == initial["orders"] + 1
    assert staged["pending"] == 1
    failure = post("/api/demo/relay?crashAfterAck=true", 503)
    assert failure["detail"] == "Injected crash after Kafka ACK before DB mark", failure
    assert state()["pending"] == 1
    assert post("/api/demo/relay")["published"] == 1
    deadline = time.monotonic() + 20
    final = state()
    while (
        final["shipments"] != initial["shipments"] + 1
        or final["duplicateAttempts"] < initial["duplicateAttempts"] + 1
    ) and time.monotonic() < deadline:
        time.sleep(0.1)
        final = state()
    assert final["pending"] == 0
    assert final["inboxReceipts"] == initial["inboxReceipts"] + 1
    assert final["shipments"] == initial["shipments"] + 1
    assert final["duplicateAttempts"] >= initial["duplicateAttempts"] + 1
    print("PASS: ACK/crash/redelivery was handled as a duplicate with one shipment")

    def scenario(query):
        post("/api/demo/stock/reset")
        post("/api/demo/stock/scenario?" + query)

    def stock(expected=200, attempts=1):
        # Deltas are a smoke-test assertion on an otherwise idle local stand,
        # not per-request accounting from shared counters in the application.
        def count():
            text = request("/actuator/prometheus", json_response=False)
            return sum(float(line.split()[-1]) for line in text.splitlines()
                       if line.startswith("demo_stock_attempts_total{"))
        before = count()
        result = post("/api/demo/stock", expected)
        actual = count() - before
        assert actual == attempts, (result, actual, attempts)
        print(f"PASS: {int(actual)} physical HTTP attempts")
        return result

    try:
        scenario("failures=2")
        result = stock(attempts=3)
        assert result["success"], result
        print("PASS: two transient failures recover on the third attempt")

        scenario("failures=10&status=400")
        result = stock(503)
        assert not result["success"], result
        assert result["state"] == "CLOSED", result
        print("PASS: downstream 400 is not retried and does not trip the circuit")

        scenario("failures=100")
        stock(503, attempts=3)
        stock(503, attempts=1)
        result = stock(503, attempts=0)
        assert result["state"] == "OPEN", result
        post("/api/demo/stock/scenario?failures=0")
        time.sleep(5.2)
        assert stock()["state"] == "HALF_OPEN"
        assert stock()["state"] == "CLOSED"
        print("PASS: OPEN rejects without HTTP; two HALF_OPEN probes recover")

        scenario("delayMs=1200")
        result = stock(503, attempts=3)
        assert result["result"] == "ResourceAccessException", result
        assert result["elapsedMs"] < 3500, result
        print("PASS: slow downstream calls are bounded by read timeouts")
    finally:
        # Leave the public teaching dependency healthy for the next demo.
        post("/api/demo/stock/scenario?failures=0&delayMs=0")
        post("/api/demo/stock/reset")

    print("All live API scenarios passed")


if __name__ == "__main__":
    main()
