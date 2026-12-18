"""Summarize Flank failures without publishing raw device logs or exception messages."""

import sys
import xml.etree.ElementTree as ET

from pageload_benchmark import SCENARIO_BY_BENCHMARK_NAME


FAILURE_MARKERS = (
    "processDied",
    "processChanged",
    "privacyConfig=transientRequestFailed",
    "privacyConfig=requestFailed",
    "privacyConfig=persistenceFailed",
    "privacyConfig=readinessTimeout",
    "Unexpected privacy config status",
    "Failed to clear benchmark app data",
    "Measured process did not restart",
    "Mock environment failed",
    "Mock environment never reported seeded",
    "Mock environment never reported ready",
    "User allow list mismatch",
    "User allow list did not settle",
    "Browser tab was not shown after onboarding",
)


def summarize(report):
    try:
        tests = ET.parse(report)
    except (OSError, ET.ParseError):
        return "No readable JUnit report. Check the Flank step for Firebase Test Lab details."

    failures = []
    for test in tests.iter("testcase"):
        scenario = SCENARIO_BY_BENCHMARK_NAME.get(test.get("name"), "Unknown scenario")
        for failure in test.findall("failure") + test.findall("error"):
            message = failure.get("message", "") + " " + (failure.text or "")
            reason = next((marker for marker in FAILURE_MARKERS if marker in message), "Other failure")
            failures.append(f"- {scenario}: {reason}")

    return "\n".join(failures) or "No failed tests in the JUnit report. Check the Flank step for Firebase Test Lab details."


if __name__ == "__main__":
    print("### Page-load benchmark failure\n")
    print(summarize(sys.argv[1]))
