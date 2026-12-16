import json
import shlex
import sys

PACKAGE = "dev.paperreader.app"
PACKAGE_ACTIONS = {
    "uninstall": "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
    "clear": "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
}
COMMIT_ALL = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
SHORT_WITH_VALUE = set("mFCct")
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


def segments(words):
    current = []
    for word in words:
        if is_separator(word):
            if current:
                yield current
            current = []
        else:
            if any(c.isspace() for c in word):
                yield from segments(tokens(word))
            current.append(word)
    if current:
        yield current


def package_violation(words):
    for segment in segments(words):
        if PACKAGE in segment:
            for action, message in PACKAGE_ACTIONS.items():
                if action in segment:
                    return message
    return None


def git_commit_all(words):
    for segment in segments(words):
        names = [word.replace("\\", "/").rsplit("/", 1)[-1].lower() for word in segment]
        if "git" not in names and "git.exe" not in names or "commit" not in segment:
            continue
        if commit_stages_all(segment[segment.index("commit") + 1:]):
            return True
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
    if "paperreader" not in command and "commit" not in command:
        return 0
    words = tokens(command)
    message = package_violation(words)
    if message:
        print(message, file=sys.stderr)
        return 2
    if git_commit_all(words):
        print(COMMIT_ALL, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
