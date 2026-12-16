import json
import re
import sys

QUOTED = re.compile(r"'[^']*'|\"(?:[^\"\\]|\\.)*\"")

RULES = (
    (
        re.compile(r"\buninstall\s+(?:-k\s+)?dev\.paperreader\.app(?![.\w])"),
        "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
        False,
    ),
    (
        re.compile(r"\bpm\s+clear\s+(?:--user\s+\d+\s+)?dev\.paperreader\.app(?![.\w])"),
        "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
        False,
    ),
    (
        re.compile(r"\bgit\b[^|;&\n]*\bcommit\b[^|;&\n]*\s(?:--all\b|-[A-Za-z]*a[A-Za-z]*\b)"),
        "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly.",
        True,
    ),
)


def main() -> int:
    try:
        payload = json.load(sys.stdin)
    except ValueError:
        return 0
    command = str((payload.get("tool_input") or {}).get("command") or "")
    unquoted = QUOTED.sub("''", command)
    for pattern, message, ignore_quoted in RULES:
        if pattern.search(unquoted if ignore_quoted else command):
            print(message, file=sys.stderr)
            return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
