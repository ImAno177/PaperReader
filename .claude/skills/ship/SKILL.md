---
name: ship
description: Merge this repository's PRs. Adds what cstack's shipping playbook lacks here. Use for "review and merge", "merge all branches", or "batch the small PRs".
---

# Ship

Follow cstack's shipping playbook and the [local gate](../../../docs/TESTING.md#local-gate). Delete this skill once
ImAno177/cstack#43 and #44 land.

- Batch branches of one concern into one PR. Close each source PR with "Batched into #N." and delete its branch. Keep schema and security changes in their own PRs.
- Guard a branch pushed minutes ago with its exact SHA; another agent may still be on it.
- Tell the verifier that no PR check exists here.
- Run the merge command whole, never inside `$(...)`, so cstack's merge hook sees it.
- Where `gh pr` is refused, merge with
  `gh api -X PUT repos/ImAno177/PaperReader/pulls/<n>/merge -f merge_method=squash -f sha=<sha>`. `gh pr edit` fails; use
  `gh api -X PATCH repos/ImAno177/PaperReader/pulls/<n> -F body=@<file>`.
