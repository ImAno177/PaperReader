import json
import sys

PACKAGE = "dev.paperreader.app"
PACKAGE_MESSAGES = {
    "uninstall": "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead.",
    "clear": "Blocked: clearing dev.paperreader.app wipes the user's library. Use the .uitest package instead.",
}
COMMIT_ALL = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
SMART_QUOTES = str.maketrans({
    "\u201c": '"', "\u201d": '"', "\u201e": '"', "\u201f": '"',
    "\u2018": "'", "\u2019": "'", "\u201a": "'", "\u201b": "'",
})
SEPARATORS = ";&|()\n"
SEPARATOR = object()
DOUBLE_QUOTE_ESCAPES = '"\\$`'
WRAPPERS = {"env", "sudo", "su", "time", "nohup", "command", "exec", "xargs"}
SHELLS = {"sh", "bash", "zsh", "dash", "pwsh", "powershell", "cmd"}
DEVICE_TOOLS = {"adb", "pm", "cmd"}
SHORT_WITH_VALUE = set("mFCct")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}


def words(command):
    result = []
    current = []
    started = False
    quote = None
    index = 0
    length = len(command)
    while index < length:
        char = command[index]
        following = command[index + 1:index + 2]
        if quote == "'":
            if char == "'":
                quote = None
            else:
                current.append(char)
        elif quote == '"':
            if char == '"':
                quote = None
            elif char == "\\" and following in ("\n", "\r"):
                index += 2 if command[index + 1:index + 3] == "\r\n" else 1
            elif char == "\\" and following and following in DOUBLE_QUOTE_ESCAPES:
                index += 1
                current.append(following)
            else:
                current.append(char)
        elif char == "$" and following in ("'", '"'):
            pass
        elif char in "'\"":
            quote = char
            started = True
        elif char in "\\`" and following in ("\n", "\r"):
            index += 2 if command[index + 1:index + 3] == "\r\n" else 1
        elif char == "\\" and following:
            index += 1
            current.append(following)
            started = True
        elif char == "`" and (current or started) and following:
            index += 1
            current.append(following)
        elif char == "`" or char in SEPARATORS or char.isspace():
            if current or started:
                result.append("".join(current))
            current = []
            started = False
            if not char.isspace() or char == "\n":
                result.append(SEPARATOR)
        else:
            current.append(char)
            started = True
        index += 1
    if current or started:
        result.append("".join(current))
    return result


def segments(command):
    current = []
    for token in words(command):
        if token is SEPARATOR:
            if current:
                yield current
            current = []
        else:
            current.append(token)
    if current:
        yield current


def program(word):
    name = word.replace("\\", "/").rsplit("/", 1)[-1].lower()
    return name[:-4] if name.endswith(".exe") else name


def command_start(segment):
    index = 0
    while index < len(segment) and (program(segment[index]) in WRAPPERS or "=" in segment[index]):
        index += 1
    return segment[index:]


def nested_commands(segment):
    start = command_start(segment)
    if start and program(start[0]) in SHELLS:
        for word in start[1:]:
            if any(c.isspace() for c in word):
                yield word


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


def violation(command, depth=0):
    if depth > 3:
        return None
    for segment in segments(command):
        start = command_start(segment)
        if not start:
            continue
        name = program(start[0])
        if name == "git" and "commit" in start:
            if commit_stages_all(start[start.index("commit") + 1:]):
                return COMMIT_ALL
        if name in DEVICE_TOOLS:
            flat = [part for word in start for part in (words(word) if any(c.isspace() for c in word) else [word])]
            if PACKAGE in flat:
                for action, message in PACKAGE_MESSAGES.items():
                    if action in flat:
                        return message
        for nested in nested_commands(segment):
            message = violation(nested, depth + 1)
            if message:
                return message
    return None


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
    message = violation(command_text(payload))
    if message:
        print(message, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
