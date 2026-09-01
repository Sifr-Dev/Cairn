#!/bin/sh
# Build the binary .deb without requiring a Debian chroot.
#
# This is a binary-only packaging channel: it installs the runnable jar built
# from this checkout, it does not repackage Debian's own source package. Run
# from anywhere:
#
#   packaging/debian/build-deb.sh
#
# The artefact is written to packaging/debian/out/.

set -eu

here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
repo=$(CDPATH= cd -- "$here/../.." && pwd)
version=$(awk '/<artifactId>cairn<\/artifactId>/{seen=1} seen && /<version>/{gsub(/.*<version>|<\/version>.*/,""); print; exit}' "$repo/pom.xml")
jar="$repo/target/cairn-$version.jar"

if [ -z "$version" ]; then
	printf 'build-deb: cannot read version from pom.xml\n' >&2
	exit 1
fi

if [ ! -f "$jar" ]; then
	printf 'build-deb: %s is missing, building with Maven\n' "$jar" >&2
	(cd "$repo" && mvn -B -ntp -DskipTests package)
fi

mkdir -p "$here/out"
rm -f "$here"/out/cairn_*.deb
make -C "$here/.." -f debian/rules binary OUT="$here/out"

deb=$(ls "$here"/out/cairn_"$version"-*.deb 2>/dev/null | head -n1)
if [ -z "$deb" ]; then
	printf 'build-deb: dpkg-deb did not produce a package\n' >&2
	exit 1
fi

printf '\nBuilt %s\n' "$deb"
sha256sum "$deb"
