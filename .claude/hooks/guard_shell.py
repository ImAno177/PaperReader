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
COMMIT_MESSAGE = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
REWORD = " The guard matches text, so if the command only mentions this, reword it or split it."
WRAPPERS = {
    "run-as", APP_PACKAGE, "su", "-c", "env", "nohup", "exec", "command", "busybox", "toybox", "sh", "bash",
    "sudo", "time", "timeout", "nice", "ionice", "stdbuf", "setsid", "strace", "watch", "if", "then", "else", "do",
    "while", "until", "fi", "done", "!",
}
NUMBER = re.compile(r"\d+(?:\.\d+)?[smhd]?")
READ_ONLY = {
    "ls", "cat", "head", "tail", "stat", "du", "df", "wc", "grep", "md5sum", "sha256sum", "file", "od", "xxd", "id",
    "pwd", "echo", "cd",
}
FIND_WRITES = {"-delete", "-exec", "-execdir", "-ok", "-okdir"}
SHELLS = {"sh", "bash", "zsh", "ksh", "dash", "ash", "mksh"}
DENY_WORDS = {"eval", "xargs", "source"}
DOT_ALLOWED = {".schema", ".tables", ".dump", ".indexes", ".headers", ".mode"}
SQL_FORBIDDEN = ("writefile", "load_extension", "edit(", "fts3_tokenizer", "attach", "vacuum")
SQL_WRITE = re.compile(r"\b(?:delete|drop|update|insert|replace|alter|vacuum\s+into)\b")
REDIRECT = re.compile(r">(?!&)(?!\s*/dev/null\b)")
CAT_HEREDOC = re.compile(
    r"(\bcat\b[^\n]{0,300}?<<-?\s*['\"]?(\w{1,64})['\"]?[^\n]{0,300}\n).*?\n\2[ \t]*(?=\n|$)", re.DOTALL
)
RAW_PACKAGE = re.compile(r"dev\.paperreader\.app(?!\.uitest)")
RAW_WRITE = re.compile(
    r"\b(?:rm|rmdir|truncate|mv|cp|dd|tee|chmod|ln|sed|sqlite3|delete|drop|update|insert|replace|alter|vacuum)\b|>"
)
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


def quoted_chunks(segment):
    chunks, current, quote = [], [], None
    for char in segment:
        if quote:
            if char == quote:
                chunks.append("".join(current))
                current, quote = [], None
            else:
                current.append(char)
        elif char in "'\"":
            quote = char
    return chunks


def words_of(text):
    return [word for word in WORD_BREAKS.split(text) if word]


def command_index(words):
    for index, word in enumerate(words):
        if program(word) in WRAPPERS or word.startswith("-") or NUMBER.fullmatch(word):
            continue
        return index
    return None


def targets_app_data(text, words):
    return (
        bool(APP_DATA_PATH.search(text))
        or "su" in {program(word) for word in words}
        or any(words[index] == "run-as" and words[index + 1] == APP_PACKAGE for index in range(len(words) - 1))
    )


def piece_allowed(words):
    if not words:
        return True
    index = command_index(words)
    if index is None:
        return False
    words = words[index:]
    if program(words[0]) == "adb":
        for marker in ("shell", "exec-out"):
            if marker in words:
                return piece_allowed(words[words.index(marker) + 1:])
        return "pull" in words
    name, args = program(words[0]), words[1:]
    if name in READ_ONLY or name == "sqlite3":
        return True
    if name == "find":
        return not FIND_WRITES & set(args) and not any(arg.startswith(("-fprint", "-fls")) for arg in args)
    return False


def sql_allowed(chunk):
    if any(token in chunk for token in SQL_FORBIDDEN) or ("readfile" in chunk and "insert" in chunk):
        return False
    if SQL_WRITE.search(chunk):
        return False
    statements = [part.strip() for part in chunk.split(";") if part.strip()]
    return bool(statements) and all(
        re.match(r"(?:select|with)\b", statement)
        or (re.match(r"pragma\b", statement) and "=" not in statement)
        for statement in statements
    )


def sqlite_allowed(segment):
    chunks = quoted_chunks(segment)
    tokens = words_of(unquoted_text(segment))
    if any("sqlite3" in chunk for chunk in chunks):
        return False
    if "sqlite3" not in tokens:
        return True
    rest = tokens[tokens.index("sqlite3") + 1:]
    while rest and rest[0].startswith("-"):
        rest.pop(0)
    if not rest or not (rest[1:] or chunks):
        return False
    if any(arg not in DOT_ALLOWED for arg in rest[1:]):
        return False
    return all(chunk.strip() in DOT_ALLOWED or sql_allowed(chunk) for chunk in chunks)


def reads_indirectly(segment, text):
    if any(token in segment for token in ("$(", "`", "<<")) or "<" in unquoted_text(segment):
        return True
    names = {program(word) for word in words_of(text)}
    return bool(names & DENY_WORDS) or "-c" not in words_of(text) and bool(names & SHELLS)


def changes_app_data(segment):
    return bool(REDIRECT.search("".join(quoted_chunks(segment))) or "\\>" in segment)


def data_violation(command):
    for piped, segment in split_outside_quotes(command):
        for text in (QUOTES.sub("", segment), QUOTES.sub(" ", segment)):
            text = text.replace("\\", "")
            if not targets_app_data(text, words_of(text)):
                continue
            if piped or reads_indirectly(segment, text) or changes_app_data(segment) or not sqlite_allowed(segment):
                return True
            source = unquoted_text(segment) if "sqlite3" in words_of(unquoted_text(segment)) else text
            if not all(piece_allowed(words_of(piece)) for piece in re.split(r"[;|&\n]", source)):
                return True
    return False


def package_text(command):
    texts = []
    for _, segment in split_outside_quotes(command):
        plain = unquoted_text(segment)
        words = words_of(plain)
        if "git" in words and ("commit" in words or "tag" in words):
            texts.append(plain)
        else:
            texts.append(QUOTES.sub("", segment))
    return "\n".join(texts).replace("\\", "")


def package_violation(command):
    for piece in re.split(r"[;|&\n`(){}]", package_text(command)):
        words = words_of(piece)
        names = {program(word) for word in words}
        if names & PACKAGE_TOOLS and names & PACKAGE_ACTIONS and PACKAGE.search(piece):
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


def violation(command):
    command = CONTINUATION.sub("", command.lower().replace(BOUNDARY, ""))
    joined = mark_boundaries(command)
    unquoted = QUOTES.sub("", joined)
    spaced = QUOTES.sub(" ", joined)
    texts = (unquoted.replace("\\", ""), spaced.replace("\\", ""), spaced.replace("\\", "/"))
    if any(commits_all(words_of(text)) for text in texts):
        return COMMIT_MESSAGE + REWORD
    prepared = CAT_HEREDOC.sub(r"\1", command)
    if package_violation(prepared):
        return PACKAGE_MESSAGE + REWORD
    if data_violation(prepared):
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
