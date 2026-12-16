import json
import re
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
WRAPPERS = {"env", "sudo", "su", "time", "nohup", "nice", "timeout", "command", "exec", "xargs"}
KEYWORDS = {"if", "then", "else", "elif", "do", "while", "until", "{", "!", "&"}
COMMAND_FLAG = re.compile(r"^(?:-\w*c|/[ck]|-command|-encodedcommand)$", re.IGNORECASE)


class HeredocBody(str):
    pass
SHELLS = {"sh", "bash", "zsh", "dash", "pwsh", "powershell", "cmd"}
DEVICE_TOOLS = {"adb", "pm", "cmd"}
SHORT_WITH_VALUE = set("mFCct")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}


def read_delimiter(command, index):
    while command[index:index + 1] in ("-", " ", "\t"):
        index += 1
    delimiter = []
    while index < len(command) and not command[index].isspace() and command[index] not in SEPARATORS:
        char = command[index]
        if char not in "'\"\\":
            delimiter.append(char)
        index += 1
    return "".join(delimiter), index


def read_bodies(command, index, delimiters):
    bodies = []
    for delimiter in delimiters:
        lines = []
        while index < len(command):
            end = command.find("\n", index)
            end = len(command) if end < 0 else end
            line = command[index:end]
            index = end + 1
            if line.strip() == delimiter:
                break
            lines.append(line)
        bodies.append(HeredocBody("\n".join(lines)))
    return bodies, index


def words(command):
    result = []
    current = []
    started = False
    quote = None
    pending = []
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
        elif command.startswith("$((", index):
            end = command.find("))", index)
            end = length if end < 0 else end + 2
            current.append(command[index:end])
            started = True
            index = end
            continue
        elif char == "$" and following in ("'", '"'):
            pass
        elif char in "'\"":
            quote = char
            started = True
        elif command.startswith("<<<", index):
            current.append("<<<")
            started = True
            index += 3
            continue
        elif command.startswith("<<", index):
            delimiter, index = read_delimiter(command, index + 2)
            if delimiter:
                pending.append(delimiter)
            continue
        elif char in "\\`" and following in ("\n", "\r"):
            index += 2 if command[index + 1:index + 3] == "\r\n" else 1
        elif char == "\\" and following and not following.isalnum():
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
            if char == "\n" and pending:
                bodies, index = read_bodies(command, index + 1, pending)
                result.extend(bodies)
                pending = []
                result.append(SEPARATOR)
                continue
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
    wrapped = False
    while index < len(segment):
        word = segment[index]
        name = program(word)
        if name in WRAPPERS:
            wrapped = True
        elif word in KEYWORDS or "=" in word and not word.startswith("-"):
            wrapped = False
        elif not (wrapped and (word.startswith("-") or word.isdigit())):
            break
        index += 1
    return segment[index:]


def nested_command(start):
    name = program(start[0])
    arguments = start[1:]
    if name == "adb":
        if "shell" not in arguments:
            return None
        arguments = arguments[arguments.index("shell") + 1:]
    elif name in SHELLS:
        marker = next((i for i, word in enumerate(arguments) if COMMAND_FLAG.match(word)), None)
        if marker is None:
            arguments = [word for word in arguments if isinstance(word, HeredocBody)]
        else:
            arguments = arguments[marker + 1:]
    else:
        return None
    return " ".join(arguments) or None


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
    if depth > 4:
        return None
    for segment in segments(command):
        start = command_start(segment)
        if not start:
            continue
        name = program(start[0])
        if name == "git" and "commit" in start:
            arguments = [word for word in start[start.index("commit") + 1:] if not isinstance(word, HeredocBody)]
            if commit_stages_all(arguments):
                return COMMIT_ALL
        if name in DEVICE_TOOLS and PACKAGE in start:
            for action, message in PACKAGE_MESSAGES.items():
                if action in start:
                    return message
        nested = nested_command(start)
        if nested:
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
