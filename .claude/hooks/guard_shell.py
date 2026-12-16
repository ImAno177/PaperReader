import json
import re
import shlex
import sys

PACKAGE = r"dev\.paperreader\.app(?![.\w])"
OPTIONS = r"(?:-{1,2}[\w-]+(?:\s+\w+)?\s+)*"
PACKAGE_RULES = (
    (
        re.compile(r"\buninstall\s+" + OPTIONS + PACKAGE),
        "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
    ),
    (
        re.compile(r"\bpm\s+clear\s+" + OPTIONS + PACKAGE),
        "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
    ),
)
COMMIT_ALL = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
SHORT_WITH_VALUE = set("mFCctS")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}


def tokens(command):
    lexer = shlex.shlex(command, posix=True, punctuation_chars=True)
    lexer.whitespace_split = True
    try:
        return list(lexer)
    except ValueError:
        return command.split()


def is_separator(token):
    return bool(token) and all(c in ";&|()\n" for c in token)


def commit_stages_all(arguments):
    index = 0
    while index < len(arguments):
        argument = arguments[index]
        index += 1
        if argument == "--":
            return False
        if argument == "--all":
            return True
        if argument.startswith("--"):
            if "=" not in argument and argument in LONG_WITH_VALUE:
                index += 1
            continue
        if argument.startswith("-") and len(argument) > 1:
            for position, flag in enumerate(argument[1:], start=1):
                if flag == "a":
                    return True
                if flag in SHORT_WITH_VALUE:
                    if position == len(argument) - 1:
                        index += 1
                    break
    return False


def git_commit_all(command):
    words = tokens(command)
    segment_has_git = False
    for index, word in enumerate(words):
        if is_separator(word):
            segment_has_git = False
            continue
        name = word.replace("\\", "/").rsplit("/", 1)[-1].lower()
        if name in ("git", "git.exe"):
            segment_has_git = True
            continue
        if segment_has_git and word == "commit":
            end = index + 1
            while end < len(words) and not is_separator(words[end]):
                end += 1
            if commit_stages_all(words[index + 1:end]):
                return True
            segment_has_git = False
    return False


def command_text(payload):
    if not isinstance(payload, dict):
        return ""
    tool_input = payload.get("tool_input")
    if not isinstance(tool_input, dict):
        return ""
    command = tool_input.get("command")
    if isinstance(command, list):
        return " ".join(str(part) for part in command)
    return command if isinstance(command, str) else ""


def main():
    try:
        payload = json.load(sys.stdin)
    except ValueError:
        return 0
    command = command_text(payload)
    unquoted = command.replace('"', " ").replace("'", " ")
    for pattern, message in PACKAGE_RULES:
        if pattern.search(unquoted):
            print(message, file=sys.stderr)
            return 2
    if git_commit_all(command):
        print(COMMIT_ALL, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
