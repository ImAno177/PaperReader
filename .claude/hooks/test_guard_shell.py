import json
import subprocess
import sys
import time
import unittest
from pathlib import Path

HOOK = Path(__file__).with_name("guard_shell.py")

BLOCKED = (
    "adb shell 'cd /data/data/dev.paperreader.app && rm -rf *'",
    "adb shell \"run-as dev.paperreader.app sh -c 'cd files && rm -rf x'\"",
    "adb shell 'cd /data/user/0/dev.paperreader.app; rm -r databases'",
    'git commit -m "$(echo "a;b")" -a',
    'git commit -m "fix: $(echo "a && b")" -a',
    'git commit -m "`"fix; x`"" -a',
    'git commit -m "a`"; b" -a',
    'git commit -m \u201cx; y\u201d -a',
    'git commit -m \u2018fix; x\u2019 -a',
    'git commit -m "$(Write-Output "a;b")" -a',
    "git commit -m $'it\\'s; ok' -a",
    'git commit -m x \x00 -a',
    'git comm\\it -a',
    'git \\commit -a',
    'git commit \\-a',
    'git commit -\\a',
    'git commit -m x -\\-all',
    'git -C "a b" commit -a',
    'git -c "user.name=A B" commit -a',
    'git -C My\\ Repo commit -a',
    'git -C "C:\\Program Files\\repo" commit -a',
    'a\\db uninstall dev.paperreader.app',
    'adb uninst\\all dev.paperreader.app',
    'adb shell pm c\\lear dev.paperreader.app',
    'git commit -m "x; y" -a',
    "git commit -m 'a && b' -a",
    'git comm""it -a',
    'git comm`it -a',
    'adb -s emulator-5554 uninstall dev.paperreader.app',
    'adb uninstall -k dev.paperreader.app',
    'adb uninstall "dev.paperreader.app"',
    "adb uninstall dev.paperreader.''app",
    'adb shell pm uninstall --user 0 dev.paperreader.app',
    "adb shell 'pm uninstall dev.paperreader.app'",
    'adb shell "pm clear dev.paperreader.app"',
    'adb shell pm clear dev.paperreader."app"',
    'adb shell pm clear dev.paperreader\\.app',
    'adb shell cmd package clear dev.paperreader.app',
    'pm clear --user current dev.paperreader.app',
    'pm   clear\tdev.paperreader.app',
    'sudo pm clear dev.paperreader.app',
    'ls; adb uninstall dev.paperreader.app',
    'git commit -a',
    'git commit -am x',
    'git commit -qam msg',
    'git commit --all -m x',
    'git commit "-am" x',
    "git commit -m x '-a'",
    'git commit -m "msg here" -a',
    'git commit -S -a',
    'git commit -m x -S --all',
    '"git" commit -a',
    'env git commit -a',
    'git -C repo commit -a -m x',
    'cd x && git commit -am y',
    'git commit -a; Write-Host ok',
    'git commit -a\n',
    'sh -c "git commit -a"',
    'C:/Program\\ Files/Git/bin/git.exe commit -a',
    'adb shell "pm clear" dev.paperreader.app',
    "adb uninstall $'dev.paperreader.app'",
    'adb uninstall dev.paper""reader.app',
    'adb uninstall dev.paperreader`.app',
    'adb uninstall dev.paper\\\nreader.app',
    "adb uninstall dev.paperreader.app; echo don't",
    'echo `git commit -a`',
    'git commit -m "" -a',
    "git commit -F '' --all",
    'git commit -m ";" -a',
    'git commit \\\n-a',
    '& "C:\\Program Files\\Git\\bin\\git.exe" commit -a',
    'git commit -m x `\n-a',
    'git commit -m x `\r\n-a',
    "git commit $'-a'",
    'git commit $"-a"',
    'git commit -m x "\\\n-a"',
    "bash -c 'adb uninstall dev.paperreader.app'",
    'if true; then git commit -a; fi',
    '{ git commit -a; }',
    'for f in x; do git commit -a; done',
    'sh -c "if true; then git commit -a; fi"',
    'cmd /c git commit -a',
    'powershell -Command git commit -a',
    'C:\\Git\\cmd\\git.exe commit -a',
    '& C:\\Git\\cmd\\git.exe commit -a',
    'adb shell "sh -c \'pm clear dev.paperreader.app\'"',
    'timeout 60 git commit -a',
    'env -i git commit -a',
    '! git commit -a',
    'cat <<< hello\ngit commit -a',
    'cat <<<"hello"\ngit commit -a',
    "echo 'a << b'\ngit commit -a",
    'echo "1 << n"\ngit commit -a',
    'echo $((1<<n))\ngit commit -a',
    "bash <<'EOF'\ngit commit -a\nEOF",
    'sh <<EOF\ngit commit -a\nEOF',
    "adb shell <<'EOF'\npm clear dev.paperreader.app\nEOF",
    'powershell -ExecutionPolicy Bypass -Command git commit -a',
    "pwsh -NoProfile -Command 'git commit -a'",
    'cat <<EOF; git commit -a\nbody\nEOF',
    'bash <<EOF && echo ok\nadb uninstall dev.paperreader.app\nEOF',
    'bash <<EOF; echo ok\ngit commit -a\nEOF',
    'sh <<EOF | tee log\nadb uninstall dev.paperreader.app\nEOF',
    'bash <<A <<B\nbody a\nA\ngit commit -a\nB',
    'cat <<A; bash <<B\nbody a\nA\ngit commit -a\nB',
    "# don't\ngit commit -a",
    "echo start\n# it's fine\nadb uninstall dev.paperreader.app",
    '# compare a << b\ngit commit -a',
    'adb uninstall dev.paperreader.app>/dev/null',
    'adb shell pm clear dev.paperreader.app>log',
    'git commit -m "$(cat <<\'EOF\'\nfix: the 5" display\nEOF\n)"\ngit commit -a -m "x"',
    "git commit -m 'Don\u2019t fix' -a",
    'echo $(git commit -a)',
    'echo "$(git commit -a)"',
    'echo "$(adb shell pm uninstall dev.paperreader.app)"',
    'echo "`git commit -a`"',
    'cat <<EOF\n$(git commit -a)\nEOF',
    'git commit -F - <<EOF\n`git commit -a`\nEOF',
    'echo $(( $(git commit -a) ))',
    'git commit -m $(cat msg) -a',
    'git commit -m "$(cat msg)" -a',
    'echo $(case a in a) git commit -a;; esac)',
    'git commit -m msg`echo` -a',
    'echo a`git commit -a`b',
    'echo `echo $(git commit -a)`',
    'powershell "git commit -a"',
    'powershell -NoProfile git commit -a',
    'sh -c \'sh -c "sh -c \\"sh -c \\\\\\"sh -c git commit -a\\\\\\"\\""\'',
    'git status && git commit --all',
    'adb uninstall dev.paperreader.app>/dev/null',
    'adb shell run-as dev.paperreader.app rm -rf files',
    'adb shell run-as "dev.paperreader.app" rm -rf files',
    'adb shell run-as dev.paperreader.app sh -c "rm -rf files/*"',
    'adb shell rm -rf /data/data/dev.paperreader.app',
    'adb shell rm -rf /data/data/dev.paperreader.app/files',
    'adb shell rm -rf "/data/data/dev.paperreader.app"',
    'adb shell rm -rf /data/user/0/dev.paperreader.app/files',
    'adb shell rm -rf /data/user/10/dev.paperreader.app',
    'adb shell "rm -rf /data/data/dev.paperreader.app/files"',
    'adb shell /system/bin/rm -rf /data/data/dev.paperreader.app',
    "adb shell 'cd /data/data/dev.paperreader.app && find . -delete'",
    'adb shell "cd /data/user/0/dev.paperreader.app && find . -delete"',
    "adb shell 'cd /data/data/dev.paperreader.app && find . -exec rm {} \\;'",
    "adb shell run-as dev.paperreader.app find files -delete",
    "adb shell run-as dev.paperreader.app truncate -s 0 databases/paper.db",
    "adb shell 'cd /data/data/dev.paperreader.app && truncate -s 0 databases/paper.db'",
    "adb shell 'cd /data/data/dev.paperreader.app && mv files /sdcard/'",
    "adb shell run-as dev.paperreader.app mv files/a files/b",
    "adb shell run-as dev.paperreader.app cp /sdcard/x files/x",
    "adb shell run-as dev.paperreader.app dd if=/sdcard/x of=files/x",
    "adb shell 'cd /data/data/dev.paperreader.app && echo x > files/prefs'",
    "adb shell run-as dev.paperreader.app sh -c 'echo x >> files/log'",
    "adb shell run-as dev.paperreader.app sh -c 'echo x &> files/log'",
    "adb shell 'run-as dev.paperreader.app cat files/x | tee files/y'",
    "adb shell 'cd /data/data/dev.paperreader.app && sed -i s/a/b/ databases/x'",
    "adb shell run-as dev.paperreader.app sed -i.bak s/a/b/ files/x",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'UPDATE papers SET a = 1'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'INSERT INTO papers VALUES (1)'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'REPLACE INTO papers VALUES (1)'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'ALTER TABLE papers ADD c'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db \"VACUUM INTO '/sdcard/x.db'\"",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT 1; DELETE FROM papers'",
    "adb shell 'cd /data/data/dev.paperreader.app && rmdir files/x'",
    "adb shell run-as dev.paperreader.app chmod 000 files",
    "adb shell run-as dev.paperreader.app ln -sf /sdcard/x files/y",
    "adb shell 'cd /data/data/dev.paperreader.app; ls; rm -rf files'",
    "adb shell 'run-as dev.paperreader.app sh -c \"echo > files/x\"'",
    "adb shell 'run-as dev.paperreader.app cat files/x; echo x > files/y'",
    "adb shell run-as dev.paperreader.app sh -c echo x \\> files/y",
    "adb shell run-as dev.paperreader.app echo $(rm files/a)",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'DELETE FROM papers'",
    "ADB SHELL RUN-AS DEV.PAPERREADER.APP RM -RF FILES",
    "adb shell 'CD /DATA/DATA/DEV.PAPERREADER.APP && RM -RF *'",
    "ADB SHELL 'RUN-AS DEV.PAPERREADER.APP SQLITE3 DATABASES/PAPER.DB \"DROP TABLE PAPERS\"'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db \"drop table papers\"",
    "adb shell 'sqlite3 /data/data/dev.paperreader.app/databases/paper.db \"DELETE FROM papers\"'",
    "adb shell su -c 'rm -rf /data/data/dev.paperreader.app/files'",
    "adb shell su 0 run-as dev.paperreader.app rm -rf files",
    "adb shell su -c 'truncate -s 0 /data/user/0/dev.paperreader.app/databases/paper.db'",
    "adb shell run-as dev.paperreader.app eval rm x",
    "adb shell run-as dev.paperreader.app $(echo rm) x",
    "adb shell run-as dev.paperreader.app `echo rm` x",
    "adb shell run-as dev.paperreader.app $(printf rm) x",
    "adb shell run-as dev.paperreader.app sh <<EOF\nrm -rf files\nEOF",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db <<EOF\nDELETE FROM papers;\nEOF",
    "printf 'rm -rf files' | adb shell run-as dev.paperreader.app sh",
    "adb shell run-as dev.paperreader.app sh",
    "adb shell 'run-as dev.paperreader.app sh'",
    "adb shell su 0 sh",
    "adb shell run-as dev.paperreader.app toybox sh",
    "adb shell run-as dev.paperreader.app xargs rm",
    "adb shell run-as dev.paperreader.app source files/x.sh",
    "adb shell 'cd /data/data/dev.paperreader.app && . ./x.sh'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db",
    "printf 'DELETE FROM papers' | adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT 1'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db < files/x.sql",
    "adb shell 'run-as dev.paperreader.app cat files/x | sh'",
    "adb shell run-as dev.paperreader.app toybox rm x",
    "adb shell run-as dev.paperreader.app sh -c 'toybox rm x'",
    "adb shell su -c 'toybox rm files/x'",
    'adb shell run-as dev.paperreader.app sh -c "command rm x"',
    "adb shell run-as dev.paperreader.app perl -e 'unlink \"files/x\"'",
    "adb shell run-as dev.paperreader.app python -c \"import shutil; shutil.rmtree('files')\"",
    "adb shell run-as dev.paperreader.app tee files/y",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'PRAGMA user_version = 2'",
    "adb shell run-as dev.paperreader.app find files -fprint x",
    "adb shell run-as dev.paperreader.app find files -execdir rm {} ;",
    "adb push x /data/data/dev.paperreader.app/files/",
    "adb shell run-as dev.paperreader.app",
    "adb shell 'run-as dev.paperreader.app sh -c \"cat x | sh\"'",
    "timeout 30 adb uninstall dev.paperreader.app",
    "nice -n 5 adb shell pm clear dev.paperreader.app",
    "ionice -c 3 adb uninstall dev.paperreader.app",
    "stdbuf -o0 adb uninstall dev.paperreader.app",
    "setsid adb uninstall dev.paperreader.app",
    "strace -f adb uninstall dev.paperreader.app",
    "watch adb uninstall dev.paperreader.app",
    "time adb uninstall dev.paperreader.app",
    "echo ok | xargs adb uninstall dev.paperreader.app",
    "env FOO=1 adb uninstall dev.paperreader.app",
    "adb shell run-as dev.paperreader.app sqlite3 -readonly databases/paper.db \".output files/x\"",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db \"SELECT 1\" \".shell rm files/x\"",
    "adb shell run-as dev.paperreader.app sqlite3 -readonly databases/paper.db \".shell rm files/x\"",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db \"SELECT writefile('files/x','a')\"",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT load_extension(\"x\")'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'ATTACH \"/sdcard/x\" AS x'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT 1; ATTACH \"/sdcard/x\" AS x'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'WITH x AS (SELECT 1) DELETE FROM papers'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'PRAGMA writable_schema=1'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT fts3_tokenizer(\"x\")'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT readfile(\"x\"); INSERT INTO t VALUES (1)'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .shell rm files/x",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .schema files/x",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db '.output files/x'",
)

POWERSHELL_BLOCKED = (
    'adb uninstall \u201cdev.paperreader.app\u201d',
    'adb uninstall dev.paperreader.\u2018app\u2019',
    'git commit \u201c-a\u201d',
    'git commit \u201b-a\u201b',
)

MENTIONS_BLOCKED = (
    'git commit -m "fix -a flag"',
    "git commit -m '-a'",
    'git commit -F -a',
    'git commit -m x -- -a',
    "echo \u0111\u1ecdc \u8ad6\u6587 && git commit -m 'th\xeam -a'",
    'git commit -m "a; -a"',
    'git commit -m "add -a option" && git push',
    'gh pr create --title t --body "uses git commit -a"',
    'git commit -m "fix: stop git commit -a in hooks"',
    "cat <<'EOF' > notes.md\nNever run git commit -a here.\nEOF",
    "cat > n.md <<'EOF'\n```bash\ngit commit -a\n```\nEOF",
    "git commit -F - <<'EOF'\nfix: never git commit -a\nEOF",
    "cat <<EOF > notes.md\nbash -c 'git commit -a'\nEOF",
    'echo ok # git commit -a',
    'git commit -m "$(cat <<\'EOF\'\nfix: never git commit -a\nEOF\n)"',
    "cat <<'EOF'\n$(git commit -a)\nEOF",
)

ALLOWED = (
    "adb shell 'cd /data/data/dev.paperreader.app.uitest && rm -rf *'",
    "adb shell 'cd /data/data/dev.paperreader.app && ls'",
    'git commit -m "x" && ls -la',
    'git commit -m "x"; ls -la',
    'git commit -m "x" && grep -a pattern file',
    'git commit -m "fix" && gh pr create -t t -a @me',
    'git commit -m x | tee -a log',
    'adb uninstall dev.paperreader.app.uitest',
    'adb shell pm clear dev.paperreader.app.uitest',
    'adb uninstall dev.paperreader.app.benchmark',
    'adb install app.apk',
    'git commit --message=-a',
    'git commit --amend',
    'git commit -C HEAD',
    'git add -A && git commit -m x',
    'git log -a',
    'echo commit -a',
    'git commit -m "unbalanced',
    '& "C:\\Program Files\\Git\\bin\\git.exe" commit -m x',
    'git commit -m "fix: clear dev.paperreader.app cache"',
    'gh pr create --body "do not uninstall dev.paperreader.app"',
    'adb -s emulator-5558 install app.apk',
    'git branch -a',
    'git commit -m "$(cat msg)"',
    'adb shell pm list packages dev.paperreader.app',
    'adb shell rm -rf /data/data/dev.paperreader.app.uitest',
    'adb shell rm -rf /data/user/0/dev.paperreader.app.uitest/files',
    'adb shell run-as dev.paperreader.app.uitest rm -rf files',
    'adb shell ls /data/data/dev.paperreader.app',
    'adb shell run-as dev.paperreader.app cat files/x',
    'adb shell run-as dev.paperreader.app ls',
    'adb shell run-as dev.paperreader.app ls files',
    'adb shell run-as dev.paperreader.app cat files/x',
    'run-as dev.paperreader.app ls -la files | grep mv',
    'adb shell run-as dev.paperreader.app ls files && grep -rn rm docs',
    "adb shell 'run-as dev.paperreader.app ls files && grep -rn rm docs'",
    "adb shell 'run-as dev.paperreader.app ls -la files' | grep mv",
    'adb shell run-as dev.paperreader.app cat files/x > out.txt',
    'adb shell run-as dev.paperreader.app cat files/x > /sdcard/x',
    'ADB SHELL RUN-AS DEV.PAPERREADER.APP.UITEST RM -RF FILES',
    "adb shell run-as dev.paperreader.app sh -c 'ls files'",
    "adb shell run-as dev.paperreader.app head -n 5 files/x",
    "adb shell run-as dev.paperreader.app grep -r rm files",
    "adb shell run-as dev.paperreader.app cat files/x | head -n 1",
    "adb shell run-as dev.paperreader.app ls ./files",
    "adb shell run-as dev.paperreader.app.uitest sh <<EOF\nrm -rf files\nEOF",
    "adb shell run-as dev.paperreader.app.uitest sqlite3 databases/x",
    "printf x | grep y",
    'rg "clear" app/src && adb shell monkey -p dev.paperreader.app 1',
    'cat > n.md <<EOF\nadb uninstall dev.paperreader.app\nEOF\ngit status',
    "cat > notes.md <<EOF\nadb uninstall dev.paperreader.app\nEOF",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .schema",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .tables",
    'adb shell run-as dev.paperreader.app sqlite3 databases/paper.db ".schema"',
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'PRAGMA user_version'",
    "adb shell run-as dev.paperreader.app find files -name '*.db'",
    "adb shell run-as dev.paperreader.app pwd",
    'git commit -m "adb uninstall dev.paperreader.app"',
    'git tag -m "adb uninstall dev.paperreader.app" v1.0',
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .indexes",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .mode",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db .dump",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT 1; SELECT 2'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'WITH x AS (SELECT 1) SELECT * FROM x'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db \"PRAGMA table_info(papers)\"",
    'adb shell run-as dev.paperreader.app ls > /dev/null',
    'adb shell run-as dev.paperreader.app ls 2>/dev/null',
    'adb shell run-as dev.paperreader.app cat files/x 2>&1',
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT count(*) FROM papers'",
    "adb shell run-as dev.paperreader.app sqlite3 databases/paper.db 'SELECT dropped FROM t'",
    "adb shell 'cd /data/data/dev.paperreader.app && find . -name x.db'",
    "adb shell 'cd /data/data/dev.paperreader.app && find . -type f'",
    'adb pull /data/data/dev.paperreader.app/files/x.txt .',
    'adb pull /data/user/0/dev.paperreader.app/databases/paper.db .',
    'adb shell screencap -p /sdcard/x.png',
    "adb shell run-as dev.paperreader.app.uitest sqlite3 databases/x 'DELETE FROM t'",
    "adb shell 'cd /data/data/dev.paperreader.app.uitest && truncate -s 0 databases/x.db'",
    "adb shell 'cd /data/data/dev.paperreader.app.uitest && find . -delete'",
    "adb shell run-as dev.paperreader.app.uitest mv files/a files/b",
    'adb shell mv /sdcard/a /sdcard/b',
    "adb shell 'cat /sdcard/a > /sdcard/b'",
    'adb logcat -d',
    "sh -c 'git log -a'",
    'bash scripts/check.sh -a',
    "git commit -m 'Don\u2019t fix'",
    'git status 2>&1 | tail -3',
    'git log --grep commit --all',
    'git -C repo log -a',
    'git log --grep commit --all',
    'git commit -uall -m x',
    'git commit -ma',
    'echo $($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($($(',
)

BOM_BLOCKED = b"\xef\xbb\xbf" + json.dumps({"tool_input": {"command": "git commit -a"}}).encode()

RAW_ALLOWED = ("", "{", "[]", '"hello"', "null", '{"tool_input": "pm clear dev.paperreader.app"}',
               '{"tool_input": {"command": 5}}', "{}", "[" * 100_000)


def run(data):
    return subprocess.run([sys.executable, "-I", str(HOOK)], input=data.encode("utf-8"), capture_output=True)


def command(text, tool="Bash"):
    return json.dumps({"tool_name": tool, "tool_input": {"command": text}}, ensure_ascii=False)


class GuardShellTest(unittest.TestCase):
    def test_blocks_destructive_commands(self):
        for text in BLOCKED:
            with self.subTest(text=text):
                result = run(command(text))
                self.assertEqual(2, result.returncode)
                self.assertTrue(result.stderr.startswith(b"Blocked:"))

    def test_blocks_powershell_curly_quotes(self):
        for text in POWERSHELL_BLOCKED:
            with self.subTest(text=text):
                self.assertEqual(2, run(command(text, "PowerShell")).returncode)

    def test_blocks_commands_that_only_mention_a_blocked_command(self):
        for text in MENTIONS_BLOCKED:
            with self.subTest(text=text):
                self.assertEqual(2, run(command(text)).returncode)

    def test_allows_safe_commands(self):
        for text in ALLOWED:
            with self.subTest(text=text):
                self.assertEqual(0, run(command(text)).returncode)

    def test_ignores_payloads_without_a_command(self):
        for data in RAW_ALLOWED:
            with self.subTest(data=data):
                self.assertEqual(0, run(data).returncode)

    def test_reads_payloads_with_a_byte_order_mark(self):
        result = subprocess.run([sys.executable, "-I", str(HOOK)], input=BOM_BLOCKED, capture_output=True)
        self.assertEqual(2, result.returncode)

    def test_inspects_list_commands(self):
        self.assertEqual(2, run(json.dumps({"tool_input": {"command": ["git", "commit", "-a"]}})).returncode)

    def test_malformed_payloads_with_app_data_writes_are_blocked(self):
        for data in (
            '{"tool_input": {"command": "adb shell run-as dev.paperreader.app rm -rf files"',
            "not json dev.paperreader.app cp a b",
            "not json DEV.PAPERREADER.APP sqlite3 db 'DELETE FROM t'",
            "not json dev.paperreader.app > files/x",
        ):
            with self.subTest(data=data):
                result = run(data)
                self.assertEqual(2, result.returncode)
                self.assertTrue(result.stderr.startswith(b"Blocked:"))

    def test_malformed_payloads_without_app_data_writes_are_allowed(self):
        for data in (
            "not json dev.paperreader.app ls files",
            "not json dev.paperreader.app.uitest rm -rf files",
            "not json rm -rf files",
        ):
            with self.subTest(data=data):
                self.assertEqual(0, run(data).returncode)

    def test_large_commands_finish_quickly(self):
        shapes = ("echo " + "a" * 1_000_000, "git commit " + "a" * 1_000_000, "git commit " * 90_000,
                  "git -C " * 150_000, "git -C x " * 100_000, "'" * 1_000_000, "\\" * 1_000_000)
        for text in shapes:
            with self.subTest(size=len(text)):
                started = time.monotonic()
                run(command(text))
                self.assertLess(time.monotonic() - started, 10)


if __name__ == "__main__":
    unittest.main()
