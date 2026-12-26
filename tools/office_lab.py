"""Generate native Writer/Calc PDF exports for the offline structural lab."""
import csv
import subprocess
import sys

import structural_lab as lab


def main():
    work = lab.root
    (work / "report.txt").write_text("NEXVARY MC 1.5.1 - Writer test\n", encoding="utf-8")
    (work / "sheet.csv").write_text("Name,Count\nMC,12\n", encoding="utf-8")
    subprocess.run(["soffice", "-env:UserInstallation="+(work / "profile").as_uri(),
                    "--headless", "--convert-to", "pdf", "--outdir", lab.inputs,
                    work / "report.txt", work / "sheet.csv"], check=True, timeout=120)
    original = lab.hashes()
    assert set(original) == {"report.pdf", "sheet.pdf"}
    lab.run()
    assert original == lab.hashes()
    subprocess.run([sys.executable, lab.repo / "tools/deep_verify.py", work], check=True)
    with (work / "privacy.csv").open() as f:
        rows = list(csv.DictReader(f))
    assert {row["fixture"] for row in rows} == set(original)
    for row in rows:
        with lab.pymupdf.open(lab.inputs / row["fixture"]) as doc:
            expected = "Writer test" if row["fixture"] == "report.pdf" else "Count"
            assert expected in doc[0].get_text()
        assert row["structure"] == row["visual"] == row["privacy"] == "PASS"
    print("PASS native Writer and Calc PDF exports in both modes")


if __name__ == "__main__":
    main()
