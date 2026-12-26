"""Check the final AndroidJUnitRunner report, not the duplicate live trace."""
from pathlib import Path
import re
import sys


def check(text):
    _, marker, summary = text.rpartition("There were 2 failures:")
    if not marker or not re.search(r"^Tests run: 2,\s+Failures: 2\s*\Z", summary, re.M):
        raise ValueError("Missing two-test failure summary")
    failures = re.findall(
        r"^[12]\) (\w+)\(com\.nexvary\.mc\.MixedBatchTest\)\njava\.lang\.AssertionError(?::.*)?$",
        summary, re.M)
    if sorted(failures) != ["actionableDiagnosticsDoNotLeakProviderMessages",
                            "retryRechecksActualFormatAndPreservesExplicitPdfChoice"]:
        raise ValueError("Unexpected RC3 failure type or method")


if __name__ == "__main__":
    check(Path(sys.argv[1]).read_text())
