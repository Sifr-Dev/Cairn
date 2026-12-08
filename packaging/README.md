# Distribution packaging

Cairn 0.1.2, from the source tag `v0.1.2`. These recipes install the runnable
Spring Boot jar and a small launcher. They do not install PostgreSQL, a JWT
secret, a systemd unit or a package repository.

AUR is deliberately out of scope. Nothing here has been submitted to a
distribution, tagged or published, and no package or repository is signed.

## Channels

| Channel | Recipe | Artefact | Status |
| --- | --- | --- | --- |
| Debian | `debian/` | `cairn_0.1.2-1_all.deb` | Built, payload inspected, extracted into a temporary root and run |
| Fedora | `fedora/cairn.spec` | `cairn-0.1.2-1.noarch.rpm` | Built, listed, extracted into a temporary root and run |
| openSUSE | `opensuse/cairn.spec` | `cairn-0.1.2-0.noarch.rpm` | Built and listed with host `rpmbuild` |
| Gentoo | `gentoo/cairn-0.1.2.ebuild` + `Manifest` | ebuild | Not built: no Portage on this host |
| Nix | `nix/default.nix` | Nix store path | Evaluated, built and checked with `nix-build` |

All channels use the same layout:

- `/usr/share/java/cairn/cairn.jar` - the runnable Spring Boot jar
- `/usr/bin/cairn` - launcher that resolves the jar, supports `--help` and
  `--version`, and forwards everything else to `java -jar`
- `/usr/share/doc/cairn/` - `README.md`, `CHANGELOG.md` and the license
- `/usr/share/doc/cairn/docs/` - `ARCHITECTURE.md`, `OPERATIONS.md`,
  `THREAT-MODEL.md`, `TRUST.md`, `VERIFICATION.md` and their Arabic editions
  under `docs/ar/`
- `/usr/share/licenses/cairn/LICENSE` on RPM and Nix; Debian keeps `LICENSE`
  plus its `copyright` file under `/usr/share/doc/cairn/`

The launcher looks for `../share/java/cairn/cairn.jar` relative to itself, so
the same file works from `/usr/bin` and from a Nix store prefix. `CAIRN_JAR`
still overrides the path.

## Version and source

- Version: `0.1.2`
- Tag: `v0.1.2`, commit `02fd305bf283a7da4de22c2bd5d7170c397b536c`, tagged
  2025-11-13T02:10:43+02:00
- Source tarball: `https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v0.1.2.tar.gz`
- Source size: 173852 bytes
- Source SHA-256: `bac56e2937ea6785a299ce417ace5f217e990e839d00f57eeabad4a1521454ab`
- Source SRI (Nix `src.hash`): `sha256-usVuKTfqZ4Wimc5Bes5fIX6ZDoOdAPV+6rrUoVIUVKs=`
- Source BLAKE2B: `fbbe1e1d8d8dc4d22910dad82149eb733f016fbebcb8caf690e7cb0f5787bab76f82ff5836c1ca74d5fa017e18a6abd19fddf14399be59b000e901be35a4079d`
- Source SHA-512: `2925c9acad0f6d0ba678d84cd4cdb84f9cd5362442864dac02fbd7e4ef132ed18589a822a39e339169231e006617c193f88d72d7116386cfc018cfcc14902618`

Those were checked with `sha256sum`, `nix hash file --type sha256 --sri`,
`b2sum -l 512` and `sha512sum`. The Gentoo `Manifest` pins the tarball, the
ebuild and the launcher.

The Nix fixed-output hash for the Maven dependency tree (`mvnHash`) is:

```
sha256-XIlkMX++3m4WLegB/aT1/2K1V4jHE1yAwPquoN6sPuw=
```

That is the NAR hash of the `.m2` tree `maven.buildMavenPackage` produces for
this POM with `maven-3.10.2` and `jdk27_headless` 27.0.1.1+4. It was verified by
rebuilding the fixed-output derivation with `nix-build --check`: the rebuild
re-fetched the dependency tree from Maven Central and Nix matched the hash
exactly before accepting the output.

## Built artefacts

| Artefact | SHA-256 |
| --- | --- |
| `cairn_0.1.2-1_all.deb` | `3b929d8ed2a47082c237b42ba3c180a0bad6e1d87ae08fac4febd78ce357998e` |
| `cairn-0.1.2-1.noarch.rpm` (Fedora) | `da9d2da717b6665bf2b15a66481daa8e7891f7d54f9240554f6141de99246b44` |
| `cairn-0.1.2-0.noarch.rpm` (openSUSE) | `99af368096d6cff7ced03802a996f6090fcb3401fe09c660f98e13538cefc4b4` |

These are local build hashes, not release artefacts. The `.deb` and `.rpm`
wrappers embed timestamps chosen by `dpkg-deb` and `rpmbuild`, so rebuilding
them gives different bytes; the jar payload does not (see
[Reproducible jars](#reproducible-jars)). The RPMs above were built from the
0.1.2 tag tarball, so their jar is a pre-fix build; the `.deb` was built from
this tree and carries `dde3a5d4…`.

The Nix output was
`/nix/store/5f3q2rj8rzxdg3i86vdqs8j2czrc2cbj-cairn-0.1.2`. Store paths are
build-local, not release artefacts. Its jar hashes to
`dde3a5d4c683c7a82915b0d549196f90e0a20b6e89cc05580fcbf2d57265f7ad`.

## Rebuild

Build the jar once; the Debian, Fedora and openSUSE recipes can then reuse it.
The Gentoo and Nix recipes build it themselves inside their sandbox.

```sh
mvn -B -ntp clean verify        # 191 unit/API tests, 3 container ITs, 1 skip
mvn -B -ntp -DskipTests package
```

### Debian

```sh
packaging/debian/build-deb.sh
```

The script runs `make -f debian/rules binary` from `packaging/`, stages the
package in `packaging/debian/cairn/`, and writes the `.deb` to
`packaging/debian/out/`. It builds the jar with Maven if `target/` is empty.
If `/tmp` is a small tmpfs, run it as `TMPDIR=/var/tmp packaging/debian/build-deb.sh`.
The rules file copies the whole `docs/` tree, so `docs/ar/` is installed
without a separate list to maintain.

### Fedora and openSUSE

Both specs build from the tag tarball with Maven. On a real build host the
declared `BuildRequires` must be satisfied; the local verification build used
the host JDK 27 and Maven with `--nodeps`.

```sh
topdir=/var/tmp/cairn-rpm
mkdir -p "$topdir"/{BUILD,BUILDROOT,RPMS,SOURCES,SPECS,SRPMS}
cp cairn-0.1.2.tar.gz "$topdir/SOURCES/"
cp packaging/launcher/cairn "$topdir/SOURCES/cairn-launcher"
rpmbuild -bb --nodeps --define "_topdir $topdir" packaging/fedora/cairn.spec
rpm -qlp "$topdir"/RPMS/noarch/cairn-0.1.2-1.noarch.rpm | grep docs/ar
```

Use `packaging/opensuse/cairn.spec` for the `0.1.2-0` package.

### Gentoo

The ebuild needs the Maven dependency tree available inside the network
sandbox (a populated repository or unpacked dependencies); nothing in this
repository provides that yet.

```sh
# in a Portage overlay that carries this ebuild
emerge --ask cairn
# after changing the ebuild or files/:
cd packaging/gentoo && pkgdev manifest
```

### Nix

```sh
nix-build -E 'with import <nixpkgs> {}; callPackage ./packaging/nix/default.nix {}'
```

If the POM changes the dependency set, build once with
`mvnHash = lib.fakeHash`, copy the `got: sha256-...` value into
`packaging/nix/default.nix` and rebuild. The derivation evaluates with
`jdk27_headless` 27.0.1.1+4 and `maven` 3.10.2 from nixpkgs unstable.

## Verified and pending

| Area | Verified here | Not verified here |
| --- | --- | --- |
| Jar | Two builds from this tree produce `dde3a5d4…`; a sandboxed Nix build of the same tree produces the same hash | The published `cairn-0.1.2.jar` predates the fix and cannot be reproduced (`a9e141d2…`); only OpenJDK/Temurin 27.0.1.1 was tested |
| Nix | Derivation evaluates and builds; `mvnHash` passes `nix-build --check`; output contains the jar, the wrapped launcher and `docs/` including `docs/ar/`; `cairn --version` runs from the store path | No aarch64 or Darwin build, no binary cache, no NixOS module |
| Debian | `.deb` builds with `dpkg-deb`; payload inspected; extracted into a temporary root where `usr/bin/cairn --version` reports 0.1.2; `docs/ar/` present | Not installed on a Debian or Ubuntu host; unsigned; no `lintian` run |
| Fedora | Spec builds with RPM 6.0.1; payload listed; extracted into a temporary root where `usr/bin/cairn --version` reports 0.1.2; `docs/ar/` present | Not built in `mock` against Fedora's `java-27-openjdk`; unsigned |
| openSUSE | Spec builds with host `rpmbuild`; `docs/ar/` present in the payload | Not built in OBS; unsigned |
| Gentoo | `Manifest` hashes recomputed for `AUX` and `EBUILD`; the ebuild installs `docs/` and `docs/ar/` | `emerge` was not run; the Maven dependency tree is not packaged for the sandbox |
| Debian source build | Not claimed | `dpkg-buildpackage` against the source package was not run |

## Documentation payload

Every channel installs the same set, and `docs/ar/` is part of it:

```
<doc>/README.md  <doc>/CHANGELOG.md  <doc>/LICENSE (or /usr/share/licenses/cairn)
<doc>/docs/{ARCHITECTURE,OPERATIONS,THREAT-MODEL,TRUST,VERIFICATION}.md
<doc>/docs/ar/{ARCHITECTURE,OPERATIONS,THREAT-MODEL,TRUST,VERIFICATION}.md
```

`<doc>` is `$out/share/doc/cairn` for Nix and `/usr/share/doc/cairn` for
Debian, Fedora, openSUSE and Gentoo. Debian also ships its `copyright` file.
The Arabic README (`README.ar.md`) stays at the repository root and is not part
of the installed set, matching the English `README.md` split.

## Reproducible jars

Two Maven settings make the jar byte-identical across hosts:

- `project.build.outputTimestamp` in `pom.xml` pins every archive entry and
  `META-INF/build-info.properties` to the 0.1.2 release commit time instead of
  the wall clock.
- `.mvn/jvm.config` sets `-Duser.timezone=UTC`. Maven and the Spring Boot
  plugins render that pinned timestamp in the default time zone when they write
  the NTFS/extended-timestamp extra fields, so without this a `+02:00` host and
  a UTC host produce different bytes from the same sources.

Verify with:

```sh
mvn -q clean package -DskipTests && sha256sum target/cairn-0.1.2.jar
mvn -q clean package -DskipTests && sha256sum target/cairn-0.1.2.jar
```

Both must print
`dde3a5d4c683c7a82915b0d549196f90e0a20b6e89cc05580fcbf2d57265f7ad`.
The `.deb` and `.rpm` wrappers are separate: they embed timestamps chosen by
`dpkg-deb`/`rpmbuild` and are not byte-reproducible.

## The 0.1.2 source tarball carries older recipes

The tag was cut before the packaging commit that retargeted the recipes to
0.1.2. Inside `Cairn-0.1.2.tar.gz`,
`packaging/nix/default.nix` and `packaging/gentoo/cairn-0.1.1.ebuild` are the
0.1.1 versions (the Nix recipe still has `mvnHash = lib.fakeHash`), and
`packaging/debian/rules` predates the `docs/` payload. Build packages from this
repository's `packaging/` directory, not from the copies inside the tarball;
the next tag will carry the fixed recipes.
