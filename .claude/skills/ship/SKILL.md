---
name: ship
description: Review, batch, and merge this repository's branches and PRs through the local gate, a cstack verifier verdict, a head-guarded squash merge, and a CI check on main. Use for "review and merge", "merge all branches", or "batch the small PRs".
---

# Ship

Follow cstack's shipping playbook with these repository facts. The gate is the [local gate](../../../docs/TESTING.md#local-gate),
because CI runs only on pushes to `main`.

- Batch branches of one concern into one `<type>/<summary>` branch and PR, so the gate and verifier run once. Close the source
  PRs with "Batched into #N." and delete their branches. Keep schema and security changes separate.
- A branch pushed minutes ago may still have an agent on it: guard its merge with the exact SHA.
- Tell the verifier that no PR check exists here, so it does not report one as missing.
- Merge with `gh pr merge <n> -R ImAno177/PaperReader --squash --delete-branch --match-head-commit <sha>` as the whole command,
  never inside `$(...)`. Where `gh pr` is refused, use
  `gh api -X PUT repos/ImAno177/PaperReader/pulls/<n>/merge -f merge_method=squash -f sha=<sha>`.
- `gh pr edit` fails; change a PR body with `gh api -X PATCH repos/ImAno177/PaperReader/pulls/<n> -F body=@<file>`.
- After each merge, watch the `ci.yml` run on `main` and fix a failure before the next merge.
