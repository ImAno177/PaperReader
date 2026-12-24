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
DATA_VERBS = {"rm", "truncate", "mv", "cp", "dd"}
SQL_WRITE = re.compile(r"\b(?:delete|drop)\b", re.IGNORECASE)
REDIRECT = re.compile(r">(?!&)(?!\s*/dev/null\b)")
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


def targets_app_data(text, words):
    return bool(APP_DATA_PATH.search(text)) or any(
        words[index] == "run-as" and words[index + 1] == APP_PACKAGE for index in range(len(words) - 1)
    )


def changes_app_data(text, words):
    names = {program(word) for word in words}
    return bool(
        names & DATA_VERBS
        or "-delete" in words
        or ("sqlite3" in names and SQL_WRITE.search(text))
        or REDIRECT.search(text)
    )


def removes_app_data(text, words):
    return targets_app_data(text, words) and changes_app_data(text, words)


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
    joined = mark_boundaries(CONTINUATION.sub("", command.replace(BOUNDARY, "")))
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
    if any(removes_app_data(text, words) for text, words in zip(texts, readings)):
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
    try:
        payload = json.loads(sys.stdin.buffer.read().decode("utf-8-sig", "replace"))
    except (ValueError, RecursionError):
        return 0
    message = violation(command_text(payload))
    if message:
        print(message, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
