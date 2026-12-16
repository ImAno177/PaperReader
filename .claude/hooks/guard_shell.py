import json
import re
import shlex
import sys

PACKAGE = re.compile(r"dev\.paperreader\.app(?![.\w])")
PACKAGE_ACTION = re.compile(r"\b(uninstall|clear)\b")
PACKAGE_MESSAGES = {
    "uninstall": "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
    "clear": "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
}
COMMIT_ALL = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
SEPARATORS = ";&|()`\n"
FALLBACK_WORDS = re.compile(r"[;&|()`\n]+|[^\s;&|()`]+")
SHORT_WITH_VALUE = set("mFCct")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}


def shell_flattened(command):
    joined = re.sub(r"[\\`]\r?\n", "", command)
    return re.sub(r"[\"'\\`$]", "", joined)


def tokens(command):
    lexer = shlex.shlex(command, posix=True, punctuation_chars=SEPARATORS)
    lexer.whitespace_split = True
    try:
        return list(lexer)
    except ValueError:
        return FALLBACK_WORDS.findall(command)


def is_separator(token):
    return bool(token) and all(c in SEPARATORS for c in token)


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
    words = tokens(re.sub(r"\"\"|''", "", command))
    for segment in segments(words):
        names = [word.replace("\\", "/").rsplit("/", 1)[-1].lower() for word in segment]
        if ("git" in names or "git.exe" in names) and "commit" in segment:
            if commit_stages_all(segment[segment.index("commit") + 1:]):
                return True
    return False


def package_violation(command):
    flattened = shell_flattened(command)
    if not PACKAGE.search(flattened):
        return None
    action = PACKAGE_ACTION.search(flattened)
    return PACKAGE_MESSAGES[action.group(1)] if action else None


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
    message = package_violation(command)
    if message is None and "commit" in shell_flattened(command) and git_commit_all(command):
        message = COMMIT_ALL
    if message:
        print(message, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
