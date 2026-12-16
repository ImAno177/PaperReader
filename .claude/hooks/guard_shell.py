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
    "“": '"', "”": '"', "„": '"', "‟": '"',
    "‘": "'", "’": "'", "‚": "'", "‛": "'",
})
SEPARATORS = ";&|()\n"
REDIRECTS = "<>"
DOUBLE_QUOTE_ESCAPES = '"\\$`'
WRAPPERS = {"env", "sudo", "su", "time", "nohup", "nice", "timeout", "command", "exec", "xargs"}
KEYWORDS = {"if", "then", "else", "elif", "do", "while", "until", "{", "}", "!"}
SHELLS = {"sh", "bash", "zsh", "dash", "pwsh", "powershell", "cmd"}
DEVICE_TOOLS = {"adb", "pm", "cmd"}
COMMAND_FLAG = re.compile(r"^(?:-\w*c|/[ck]|-command)$", re.IGNORECASE)
SHORT_WITH_VALUE = set("mFCct")
LONG_WITH_VALUE = {
    "--message", "--file", "--reuse-message", "--reedit-message", "--fixup", "--squash",
    "--author", "--date", "--template", "--cleanup", "--trailer", "--pathspec-from-file",
}
GIT_OPTIONS_WITH_VALUE = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env"}
SEPARATOR = object()


class HeredocBody(str):
    def __new__(cls, text, expands):
        body = super().__new__(cls, text)
        body.expands = expands
        return body


class Scanner:
    def __init__(self, command):
        self.command = command
        self.length = len(command)
        self.substitutions = []

    def tokens(self):
        tokens, _ = self.scan()
        for inner in self.substitutions:
            tokens.append(SEPARATOR)
            tokens.extend(inner)
        return tokens

    def substitution(self, index, closing):
        if closing == ")":
            inner, end = self.scan(index, closing_paren=True)
        else:
            end = index
            while end < self.length and self.command[end] != "`":
                end += 2 if self.command[end] == "\\" else 1
            inner, _ = Scanner(self.command[index:end]).scan()
            end += 1
        self.substitutions.append(inner)
        return min(end, self.length)

    def scan(self, index=0, closing_paren=False):
        tokens = []
        current = []
        started = False
        quote = None
        pending = []
        command = self.command

        def flush():
            nonlocal current, started
            if current or started:
                tokens.append("".join(current))
            current = []
            started = False

        while index < self.length:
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
                elif command.startswith("$(", index) and not command.startswith("$((", index):
                    end = self.substitution(index + 2, ")")
                    current.append(command[index:end])
                    index = end
                    continue
                elif char == "`":
                    end = self.substitution(index + 1, "`")
                    current.append(command[index:end])
                    index = end
                    continue
                else:
                    current.append(char)
            elif command.startswith("$((", index):
                end = command.find("))", index)
                end = self.length if end < 0 else end + 2
                self.substitutions.append(Scanner(command[index + 3:max(index + 3, end - 2)]).tokens())
                current.append(command[index:end])
                started = True
                index = end
                continue
            elif command.startswith("$(", index):
                end = self.substitution(index + 2, ")")
                current.append(command[index:end])
                started = True
                index = end
                continue
            elif char == "`" and not current and not started and following not in ("\n", "\r", ""):
                end = self.substitution(index + 1, "`")
                current.append(command[index:end])
                started = True
                index = end
                continue
            elif closing_paren and char == ")":
                flush()
                return tokens, index + 1
            elif char == "$" and following in ("'", '"'):
                pass
            elif char in "'\"":
                quote = char
                started = True
            elif char == "#" and not current and not started:
                end = command.find("\n", index)
                index = self.length if end < 0 else end
                continue
            elif command.startswith("<<<", index):
                flush()
                index += 3
                continue
            elif command.startswith("<<", index):
                flush()
                delimiter, quoted, index = self.read_delimiter(index + 2)
                if delimiter:
                    pending.append((delimiter, not quoted, len(tokens)))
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
            elif char in REDIRECTS:
                flush()
            elif char == "`" or char in SEPARATORS or char.isspace():
                flush()
                if char == "\n" and pending:
                    index = self.insert_bodies(tokens, pending, index + 1)
                    pending = []
                    tokens.append(SEPARATOR)
                    continue
                if not char.isspace() or char == "\n":
                    tokens.append(SEPARATOR)
            else:
                current.append(char)
                started = True
            index += 1
        flush()
        return tokens, index

    def tokens_of_substitutions(self):
        self.scan()
        return self.substitutions

    def read_delimiter(self, index):
        command = self.command
        while command[index:index + 1] in ("-", " ", "\t"):
            index += 1
        delimiter = []
        quoted = False
        while index < self.length and not command[index].isspace() and command[index] not in SEPARATORS + REDIRECTS:
            if command[index] in "'\"\\":
                quoted = True
            else:
                delimiter.append(command[index])
            index += 1
        return "".join(delimiter), quoted, index

    def insert_bodies(self, tokens, pending, index):
        bodies = []
        for delimiter, expands, position in pending:
            lines = []
            while index < self.length:
                end = self.command.find("\n", index)
                end = self.length if end < 0 else end
                line = self.command[index:end]
                index = end + 1
                if line.strip() == delimiter:
                    break
                lines.append(line)
            body = HeredocBody("\n".join(lines), expands)
            if expands:
                self.substitutions.extend(Scanner('"' + body.replace('"', '\\"') + '"').tokens_of_substitutions())
            bodies.append((position, body))
        for position, body in reversed(bodies):
            tokens.insert(position, body)
        return index


def segments(command):
    tokens = Scanner(command).tokens()
    current = []
    for token in tokens:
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
        if isinstance(word, HeredocBody):
            index += 1
            continue
        name = program(word)
        if name in WRAPPERS:
            wrapped = True
        elif word in KEYWORDS or "=" in word and not word.startswith("-"):
            wrapped = False
        elif not (wrapped and (word.startswith("-") or word.isdigit())):
            break
        index += 1
    return segment[index:]


def nested_commands(start):
    name = program(start[0])
    arguments = start[1:]
    bodies = [word for word in arguments if isinstance(word, HeredocBody)]
    plain = [word for word in arguments if not isinstance(word, HeredocBody)]
    if name == "adb":
        if "shell" not in plain:
            return []
        rest = plain[plain.index("shell") + 1:]
        return ([" ".join(rest)] if rest else []) + bodies
    if name in SHELLS:
        marker = next((i for i, word in enumerate(plain) if COMMAND_FLAG.match(word)), None)
        if marker is not None:
            return [" ".join(plain[marker + 1:])]
        return bodies
    return []


def git_subcommand(words):
    index = 1
    while index < len(words):
        word = words[index]
        if word in GIT_OPTIONS_WITH_VALUE:
            index += 2
        elif word.startswith("-"):
            index += 1
        else:
            return index
    return None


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
        plain = [word for word in start if not isinstance(word, HeredocBody)]
        name = program(start[0])
        if name == "git":
            subcommand = git_subcommand(plain)
            if subcommand is not None and plain[subcommand] == "commit":
                if commit_stages_all(plain[subcommand + 1:]):
                    return COMMIT_ALL
        if name in DEVICE_TOOLS and PACKAGE in plain:
            for action, message in PACKAGE_MESSAGES.items():
                if action in plain:
                    return message
        for nested in nested_commands(start):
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
    if not isinstance(command, str):
        return ""
    return command.translate(SMART_QUOTES) if payload.get("tool_name") == "PowerShell" else command


def main():
    try:
        payload = json.loads(sys.stdin.buffer.read().decode("utf-8", "replace"))
    except (ValueError, RecursionError):
        return 0
    try:
        message = violation(command_text(payload))
    except RecursionError:
        message = "Blocked: the command nests too deeply to check. Split it into simpler commands."
    if message:
        print(message, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
