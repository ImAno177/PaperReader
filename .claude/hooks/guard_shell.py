import json
import re
import sys

PACKAGE = re.compile(r"dev\.paperreader\.app(?![\w.])")
PACKAGE_TOOLS = {"adb", "pm", "cmd"}
PACKAGE_ACTIONS = {"uninstall", "clear"}
PACKAGE_MESSAGE = "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead."
APP_PACKAGE = "dev.paperreader.app"
APP_DATA_PATH = re.compile(r"/data/(?:data|user/\d+)/dev\.paperreader\.app(?![\w.])")
DATA_MESSAGE = "Blocked: deleting dev.paperreader.app data wipes the user's library. Use the .uitest package instead."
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


def segments(words):
    current = []
    for word in words:
        if word == BOUNDARY:
            yield current
            current = []
        else:
            current.append(word)
    yield current


def removes_app_data(words):
    for segment in segments(words):
        removals = [index for index, word in enumerate(segment) if program(word) == "rm"]
        if not removals:
            continue
        if any(APP_DATA_PATH.search(word) for word in segment[removals[0] + 1:]):
            return True
        for index in range(len(segment) - 1):
            if segment[index] == "run-as" and segment[index + 1] == APP_PACKAGE and removals[-1] >= index + 2:
                return True
    return False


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
    readings = (
        words_of(unquoted.replace("\\", "")),
        words_of(spaced.replace("\\", "")),
        words_of(spaced.replace("\\", "/")),
    )
    if any(commits_all(words) for words in readings):
        return COMMIT_MESSAGE + REWORD
    if PACKAGE.search(unquoted.replace("\\", "")):
        names = {program(word) for words in readings for word in words}
        if names & PACKAGE_TOOLS and names & PACKAGE_ACTIONS:
            return PACKAGE_MESSAGE + REWORD
    if any(removes_app_data(words) for words in readings):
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
