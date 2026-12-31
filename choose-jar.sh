#!/bin/sh
# Builds the Gathering jar you want: asks which Minecraft and which mod loader, and leaves the jar in jars/.
#
#   ./choose-jar.sh                  asks
#   ./choose-jar.sh 26.3 neoforge    does not: 26.3, 1.21.1 or both, then neoforge, fabric or both
#
# choose-jar.bat is this for Windows. Keep the two saying the same thing.
cd "$(dirname "$0")" || exit 1

usage() {
    echo "Usage: ./choose-jar.sh [26.3 | 1.21.1 | both] [neoforge | fabric | both]"
}

minecraft=$1
loader=$2

if [ -z "$minecraft" ]; then
    echo "Which Minecraft do you play?"
    echo "  1) 26.3"
    echo "  2) 1.21.1"
    echo "  3) both"
    printf "Type 1, 2 or 3: "
    read -r minecraft || exit 1
    echo
fi
case "$minecraft" in
    1 | 26.3) minecraft=26.3 ;;
    2 | 1.21.1) minecraft=1.21.1 ;;
    3 | both) minecraft=both ;;
    *) echo "\"$minecraft\" is not one of the choices."; usage; exit 1 ;;
esac

if [ -z "$loader" ]; then
    echo "Which mod loader?"
    echo "  1) NeoForge"
    echo "  2) Fabric"
    echo "  3) both"
    printf "Type 1, 2 or 3: "
    read -r loader || exit 1
    echo
fi
case "$loader" in
    1 | neoforge | NeoForge) loader=neoforge ;;
    2 | fabric | Fabric) loader=fabric ;;
    3 | both) loader=both ;;
    *) echo "\"$loader\" is not one of the choices."; usage; exit 1 ;;
esac

if [ -z "$JAVA_HOME" ] && ! command -v java > /dev/null 2>&1; then
    echo "Building needs Java, and there is none here. The one inside the Minecraft launcher does not count."
    echo "Install Java 25 from https://adoptium.net and run this again."
    exit 1
fi

echo "Building Gathering. The first time takes several minutes: Minecraft itself is downloaded and unpacked."
if sh ./gradlew --console=plain -q "-Pfor=$minecraft" "-Ploader=$loader" jars; then
    echo
    echo "Done. Copy the jar for your Minecraft and loader into your mods folder."
    if [ "$loader" != neoforge ]; then
        echo "On Fabric, Fabric API goes in beside it."
    fi
else
    echo
    echo "That did not build. What went wrong is above this line."
    exit 1
fi
