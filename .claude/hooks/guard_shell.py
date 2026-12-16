import json
import re
import sys

PACKAGE = re.compile(r"dev\.paperreader\.app(?![.\w])")
PACKAGE_ACTION = re.compile(r"\b(uninstall|clear)\b")
PACKAGE_MESSAGES = {
    "uninstall": "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
    "clear": "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
}
COMMIT_ALL = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
SMART_QUOTES = str.maketrans({"\u201c": '"', "\u201d": '"', "\u201e": '"', "\u2018": "'", "\u2019": "'", "\u201a": "'"})
SEPARATORS = ";&|()`\n"
SEPARATOR = object()
DOUBLE_QUOTE_ESCAPES = '"\\$`'
SHORT_WITH_VALUE = set("mFCct")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}


def shell_flattened(command):
    joined = re.sub(r"[\\`]\r?\n", "", command)
    return re.sub(r"[\"'\\`$]", "", joined)


def words(command):
    result = []
    current = []
    started = False
    quote = None
    index = 0
    while index < len(command):
        char = command[index]
        if quote:
            if char == quote:
                quote = None
            elif char == "\\" and quote == '"' and command[index + 1:index + 2] in tuple(DOUBLE_QUOTE_ESCAPES):
                index += 1
                current.append(command[index])
            else:
                current.append(char)
        elif char in "'\"":
            quote = char
            started = True
        elif char == "\\" and index + 1 < len(command):
            index += 1
            if command[index] not in "\r\n":
                current.append(command[index])
                started = True
        elif char in SEPARATORS or char.isspace():
            if current or started:
                result.append("".join(current))
            current = []
            started = False
            if char in SEPARATORS:
                result.append(SEPARATOR)
        else:
            current.append(char)
            started = True
        index += 1
    if current or started:
        result.append("".join(current))
    return result


def segments(tokens):
    current = []
    for token in tokens:
        if token is SEPARATOR:
            if current:
                yield current
            current = []
            continue
        if any(c.isspace() or c in SEPARATORS for c in token):
            yield from segments(words(token))
        current.append(token)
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
    for segment in segments(words(command)):
        names = [token.replace("\\", "/").rsplit("/", 1)[-1].lower() for token in segment]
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
        command = " ".join(str(part) for part in command)
    return command.translate(SMART_QUOTES) if isinstance(command, str) else ""


def main():
    try:
        payload = json.loads(sys.stdin.buffer.read().decode("utf-8", "replace"))
    except (ValueError, RecursionError):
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
