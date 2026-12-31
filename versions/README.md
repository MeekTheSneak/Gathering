# Two Minecrafts from one source

Gathering is built for Minecraft 26.3 and for Minecraft 1.21.1. The source in `common`, `neoforge` and
`fabric` is written once, for 26.3. This folder holds what 1.21.1 needs besides, and the build puts the two
together: nothing here is a copy of the mod.

To get a jar, run `choose-jar` in the folder above. The rest of this page is for changing the code.

## How a file gets to 1.21.1

For each module, the build goes through the shared source and, file by file:

1. If this folder has a file of the same path, that one is used instead.
   `versions/1.21.1/common/src/main/java/dev/gathering/server/SaveFiles.java` stands in for
   `common/src/main/java/dev/gathering/server/SaveFiles.java`.
2. If the file is listed in [`1.21.1/without.txt`](1.21.1/without.txt), it is left out: what it is for is not
   in 1.21.1.
3. Otherwise it is read through [`1.21.1/names.txt`](1.21.1/names.txt), a list of what 1.21.1 calls the
   things 26.3 has renamed. The top of that file says how its lines work.

Files that only 1.21.1 has are taken as they are. That is where Create and Create Aeronautics live
(`1.21.1/neoforge/src/main/java/dev/gathering/neoforge/compat`), because neither mod is out for 26.3.

Resources go the same way, except that the changes between the two formats - recipes, loot tables, item
definitions - are worked out by `buildSrc/src/main/groovy/gathering/OlderResources.groovy` rather than listed.

What comes out is in `versions/1.21.1/<module>/build/older`. Read it when the compiler complains about a line
you did not write; never edit it.

## Changing something

- **Most changes are made once**, in the shared source, and reach both jars.
- **A new vanilla name that 1.21.1 spells differently** is a line in `names.txt`. If the replacement would have
  to reach into a long chained call, split the call into two statements in the shared source instead.
- **Something the two do differently** goes in a small class of its own with one copy in the shared source and
  one here. `SavedBlockEntity`, `SaveFiles`, `GuiAtlas` and the loaders' `VersionExtras` are the pattern.
  Keep those small. A bug fixed in one copy has to be fixed in the other by hand.
- **The version of the mod** is in the root `gradle.properties`, for both. What 1.21.1 is built with is in
  [`1.21.1/version.properties`](1.21.1/version.properties).

## Checking it

```bash
./gradlew verify
```

runs everything for both. `-Pfor=26.3` or `-Pfor=1.21.1` does one, and does not set the other up at all.
The modules for 1.21.1 are `:1.21.1:common`, `:1.21.1:neoforge` and `:1.21.1:fabric`:

```bash
./gradlew :1.21.1:neoforge:runClient
```
