# Phase 12 review notes

These are questions for the full review. No behavior change was made in Phase 11.

## Moving identical anonymous links

In `SessionEditCommands.moveLinks`, selected entries are tracked by object identity, but membership and anchor lookup also use `containsAll` and `indexOf`. In `Link.equals`, two anonymous entries with identical saved fields compare equal even when their runtime keys differ.

Test a move after the second of two equal entries with a distinct row between them. Also move an anonymous entry into a sorted section containing an equal entry. Check the insertion point, retained sort mode and undo result.

## Native launcher test classpath

The child started by `TargetLauncherCheck` receives the test class location and JNA. With Maven's separate output directories the child failed to load `LinkTarget`. Compiling production and test classes into one directory passed. Review whether the child should also receive the production class location, then exercise both layouts.
