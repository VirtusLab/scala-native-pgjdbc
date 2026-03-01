# Project Notes

## Build

- Always use `sbtn` instead of `sbt` for faster iteration and lower token usage.
- If any changes are made to `.sbt` files (build.sbt, project/*.sbt, etc.), run `sbtn reload` before the next command so sbt picks up the changes.
