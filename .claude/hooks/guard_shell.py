import json
import re
import sys

PACKAGE = re.compile(r"dev\.paperreader\.app(?![\w.])")
PACKAGE_TOOLS = {"adb", "pm", "cmd"}
PACKAGE_ACTIONS = {"uninstall", "clear"}
PACKAGE_MESSAGE = "Blocked: dev.paperreader.app holds the user's library. Use the .uitest package instead."
COMMIT_MESSAGE = "Blocked: git commit -a stages external/ submodule pointers. Stage paths explicitly."
REWORD = " The guard matches text, so if the command only mentions this, reword it or split it."
CONTINUATION = re.compile(r"[\\`]\r?\n")
QUOTES = re.compile("[\"'`‘’‚‛“”„‟]")
WORD_BREAKS = re.compile(r"[\s;&|(){}<>$,]+")
GIT_OPTIONS_WITH_VALUE = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env"}
SHORT_WITH_VALUE = set("mFCctuS")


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
        while position < len(words) and words[position].startswith("-"):
            position += 2 if words[position] in GIT_OPTIONS_WITH_VALUE else 1
        if position >= len(words) or words[position] != "commit":
            continue
        for argument in words[position + 1:]:
            if program(argument) == "git":
                break
            if stages_all(argument):
                return True
    return False


def words_of(text):
    return [word for word in WORD_BREAKS.split(text.replace("\\", "/")) if word]


def violation(command):
    joined = CONTINUATION.sub("", command)
    unquoted = QUOTES.sub("", joined)
    readings = (words_of(unquoted), words_of(QUOTES.sub(" ", joined)))
    if any(commits_all(words) for words in readings):
        return COMMIT_MESSAGE + REWORD
    if PACKAGE.search(unquoted.replace("\\", "")):
        names = {program(word) for words in readings for word in words}
        if names & PACKAGE_TOOLS and names & PACKAGE_ACTIONS:
            return PACKAGE_MESSAGE + REWORD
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
