import json
import re
import sys

PACKAGE = re.compile(r"dev\.paperreader\.app(?![\w.])")
PACKAGE_TOOLS = {"adb", "pm", "cmd"}
PACKAGE_ACTIONS = {"uninstall", "clear"}
PACKAGE_MESSAGE = "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead."
APP_PACKAGE = "dev.paperreader.app"
APP_DATA_PATH = re.compile(r"/data/(?:data|user/\d+)/dev\.paperreader\.app(?![\w.])")
DATA_MESSAGE = "Blocked: changing dev.paperreader.app data wipes the user's library. Use the .uitest package instead."
DATA_VERBS = {"rm", "rmdir", "truncate", "mv", "cp", "dd", "tee", "chmod", "ln"}
COMMAND_PREFIXES = {"then", "do", "else", "-c", "-exec", "-execdir", "shell", "su", "sudo", "exec", "xargs", "env",
                    "nohup", "time", "busybox", "0", APP_PACKAGE}
IN_PLACE = re.compile(r"-[a-z]*i.*|--in-place.*")
DENY_WORDS = {"eval", "xargs", "source"}
SHELLS = {"sh", "bash", "zsh", "ksh", "dash", "ash", "mksh"}
SQL_WRITE = re.compile(r"\b(?:delete|drop|update|insert|replace|alter|vacuum\s+into)\b")
REDIRECT = re.compile(r">(?!&)(?!\s*/dev/null\b)")
RAW_PACKAGE = re.compile(r"dev\.paperreader\.app(?!\.uitest)")
RAW_WRITE = re.compile(r"\b(?:rm|rmdir|truncate|mv|cp|dd|tee|chmod|ln|sed|sqlite3|delete|drop|update|insert|replace|alter|vacuum)\b|>")
COMMIT_MESSAGE = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
REWORD = " The guard matches text, so if the command only mentions this, reword it or split it."
CONTINUATION = re.compile(r"[\\`]\r?\n")
QUOTES = re.compile("[\"'`‘’‚‛“”„‟]")
WORD_BREAKS = re.compile(r"[\s;&|(){}<>$,]+")
GIT_OPTIONS_WITH_VALUE = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env"}
SHORT_WITH_VALUE = set("mFCctuS")
BOUNDARY = "\x00"
FOLLOWING_COMMANDS = {
    "ls", "grep", "rg", "tee", "head", "tail", "cat", "echo", "printf", "gh", "npx", "node", "python",
    "python3", "gradlew", "adb", "cd", "pwd", "wc", "sort", "find", "sed", "awk", "sleep", "true",
}


def program(word):
    name = word.rsplit("/", 1)[-1].lower()
    return name[:-4] if name.endswith(".exe") else name


def stages_all(word):
    if word == "--all":
        return True
    if not word.startswith("-") or word.startswith("--"):
        return False
    for flag in word[1:]:
        if flag == "a":
            return True
        if flag in SHORT_WITH_VALUE or not flag.isalpha():
            return False
    return False


def commits_all(words):
    for index, word in enumerate(words):
        if program(word) != "git":
            continue
        position = index + 1
        expecting_value = False
        while position < len(words) and words[position] != BOUNDARY:
            current = words[position]
            if current == "commit" or program(current) == "git":
                break
            if current.startswith("-"):
                expecting_value = current in GIT_OPTIONS_WITH_VALUE
            elif not expecting_value:
                break
            position += 1
        if position >= len(words) or words[position] != "commit":
            continue
        position += 1
        while position < len(words) and program(words[position]) != "git":
            if words[position] == BOUNDARY and position + 1 < len(words):
                if program(words[position + 1]) in FOLLOWING_COMMANDS:
                    break
            elif stages_all(words[position]):
                return True
            position += 1
    return False


def split_outside_quotes(command):
    segments, current, quote, index, piped = [], [], None, 0, False
    while index < len(command):
        char = command[index]
        if char == "\\" and quote != "'" and index + 1 < len(command):
            current.append(command[index:index + 2])
            index += 2
            continue
        if quote:
            if char == quote:
                quote = None
        elif char in "'\"":
            quote = char
        elif char in ";|&\n":
            segments.append((piped, "".join(current)))
            current = []
            piped = char == "|"
            index += 1
            continue
        current.append(char)
        index += 1
    segments.append((piped, "".join(current)))
    return segments


def unquoted_text(segment):
    chars, quote = [], None
    for char in segment:
        if quote:
            if char == quote:
                quote = None
        elif char in "'\"":
            quote = char
        else:
            chars.append(char)
    return "".join(chars)


def quoted_text(segment):
    chars, quote = [], None
    for char in segment:
        if quote:
            if char == quote:
                quote = None
            else:
                chars.append(char)
        elif char in "'\"":
            quote = char
    return "".join(chars)


def targets_app_data(text, words):
    return (
        bool(APP_DATA_PATH.search(text))
        or "su" in {program(word) for word in words}
        or any(words[index] == "run-as" and words[index + 1] == APP_PACKAGE for index in range(len(words) - 1))
    )


def reads_indirectly(segment, text):
    if any(token in segment for token in ("$(", "`", "<<")) or "<" in unquoted_text(segment):
        return True
    words = words_of(text)
    names = {program(word) for word in words}
    if names & DENY_WORDS or "-c" not in words and names & SHELLS:
        return True
    for piece in re.split(r"[;|&\n(){}`$]", text):
        piece_words = words_of(piece)
        if any(word == "." and (index == 0 or piece_words[index - 1] in COMMAND_PREFIXES)
               for index, word in enumerate(piece_words)):
            return True
    return "sqlite3" in names and not quoted_text(segment)


def writes_data(words):
    if "-delete" in words:
        return True
    for index, word in enumerate(words):
        if index and words[index - 1] not in COMMAND_PREFIXES:
            continue
        name = program(word)
        if name in DATA_VERBS:
            return True
        if name == "sed" and any(IN_PLACE.fullmatch(arg) for arg in words[index + 1:]):
            return True
    return False


def changes_app_data(segment, text):
    if REDIRECT.search(quoted_text(segment)) or "\\>" in segment:
        return True
    words = words_of(text)
    if "sqlite3" in words and SQL_WRITE.search(text):
        return True
    return any(writes_data(words_of(piece)) for piece in re.split(r"[;|&\n(){}`$]", text))


def data_violation(command):
    for piped, segment in split_outside_quotes(command):
        for text in (QUOTES.sub("", segment), QUOTES.sub(" ", segment)):
            text = text.replace("\\", "")
            if targets_app_data(text, words_of(text)) and (
                piped or reads_indirectly(segment, text) or changes_app_data(segment, text)
            ):
                return True
    return False


def raw_violation(raw):
    text = raw.lower()
    return bool(RAW_PACKAGE.search(text) and RAW_WRITE.search(text))


def mark_boundaries(command):
    marked = []
    quote = None
    index = 0
    while index < len(command):
        char = command[index]
        if char == "\\" and quote != "'" and index + 1 < len(command):
            marked.append(command[index:index + 2])
            index += 2
            continue
        if quote:
            if char == quote:
                quote = None
        elif char in "'\"":
            quote = char
        elif char in ";|\n" or command.startswith("&&", index):
            marked.append(" " + BOUNDARY + " ")
            index += 2 if command.startswith("&&", index) else 1
            continue
        marked.append(char)
        index += 1
    return "".join(marked)


def words_of(text):
    return [word for word in WORD_BREAKS.split(text) if word]


def violation(command):
    command = CONTINUATION.sub("", command.lower().replace(BOUNDARY, ""))
    joined = mark_boundaries(command)
    unquoted = QUOTES.sub("", joined)
    spaced = QUOTES.sub(" ", joined)
    texts = (unquoted.replace("\\", ""), spaced.replace("\\", ""), spaced.replace("\\", "/"))
    readings = tuple(words_of(text) for text in texts)
    if any(commits_all(words) for words in readings):
        return COMMIT_MESSAGE + REWORD
    if PACKAGE.search(texts[0]):
        names = {program(word) for words in readings for word in words}
        if names & PACKAGE_TOOLS and names & PACKAGE_ACTIONS:
            return PACKAGE_MESSAGE + REWORD
    if data_violation(command):
        return DATA_MESSAGE + REWORD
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
    return command if isinstance(command, str) else ""


def main():
    raw = sys.stdin.buffer.read().decode("utf-8-sig", "replace")
    try:
        payload = json.loads(raw)
    except (ValueError, RecursionError):
        if raw_violation(raw):
            print(DATA_MESSAGE + REWORD, file=sys.stderr)
            return 2
        return 0
    message = violation(command_text(payload))
    if message:
        print(message, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
