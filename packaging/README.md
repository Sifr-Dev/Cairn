# Distribution packaging

Cairn 0.1.2, from the source tag `v0.1.2`. These recipes install the runnable
Spring Boot jar and a small launcher. They do not install PostgreSQL, a JWT
secret, a systemd unit or a package repository.

AUR is deliberately out of scope. Nothing here has been submitted to a
distribution, tagged or published.

## Channels

| Channel | Recipe | Artefact | Status |
| --- | --- | --- | --- |
| Debian | `debian/` | `cairn_0.1.2-1_all.deb` | Built and installed in a temporary root |
| Fedora | `fedora/cairn.spec` | `cairn-0.1.2-1.noarch.rpm` | Built and listed, installed in a temporary root |
| openSUSE | `opensuse/cairn.spec` | `cairn-0.1.2-0.noarch.rpm` | Built and listed with host `rpmbuild` |
| Gentoo | `gentoo/cairn-0.1.2.ebuild` + `Manifest` | ebuild | Not built: no Portage on this host |
| Nix | `nix/default.nix` | Nix store path | Built and booted with `nix-build` |

All channels use the same layout:

- `/usr/share/java/cairn/cairn.jar` - the runnable Spring Boot jar
- `/usr/bin/cairn` - launcher that resolves the jar, supports `--help` and
  `--version`, and forwards everything else to `java -jar`
- `/usr/share/doc/cairn/` - English documentation, changelog and license
- `/usr/share/licenses/cairn/LICENSE` on RPM and Nix

The launcher looks for `../share/java/cairn/cairn.jar` relative to itself, so
the same file works from `/usr/bin` and from a Nix store prefix. `CAIRN_JAR`
still overrides the path.

## Version and source

- Version: `0.1.2`
- Tag: `v0.1.2`
- Source tarball: `https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v0.1.2.tar.gz`
- Source SHA-256: `bac56e2937ea6785a299ce417ace5f217e990e839d00f57eeabad4a1521454ab`
- Source BLAKE2B: `fbbe1e1d8d8dc4d22910dad82149eb733f016fbebcb8caf690e7cb0f5787bab76f82ff5836c1ca74d5fa017e18a6abd19fddf14399be59b000e901be35a4079d`

The Gentoo `Manifest` pins that tarball, the ebuild and the launcher.

## Built artefacts

| Artefact | SHA-256 |
| --- | --- |
| `cairn_0.1.2-1_all.deb` | `642e2b99ef39f77fc832aa55be6736b9e53318385d704b35bd23c44c16ad700c` |
| `cairn-0.1.2-1.noarch.rpm` (Fedora) | `7564e33f4ec89a1095cdfa7d911ab3b076a696c552368e33900b2ea203e0609a` |
| `cairn-0.1.2-0.noarch.rpm` (openSUSE) | `b2656ff3bf139018af5a09795809c6211db0cb49dfd184e53d8e60798159a7ba` |

The Nix output was
`/nix/store/64cqvdgz18k9b5c1n4z6rr9hhlr4pq24-cairn-0.1.2`. Store paths are
build-local, not release artefacts.

## Rebuild

Build the jar once; every recipe can then reuse it.

```sh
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

`packaging/debian/` is the Debian packaging directory, so a normal
`dpkg-buildpackage -b -us -uc -d` can be run from `packaging/` as well. Both
that path and `build-deb.sh` were verified.

### Fedora and openSUSE

Both specs build from the tag tarball with Maven. On a real build host the
declared `BuildRequires` must be satisfied; the local verification build used
`--nodeps` because the host is not Fedora or openSUSE.

```sh
top=/var/tmp/cairn-rpm
mkdir -p "$top"/{BUILD,BUILDROOT,RPMS,SPECS,SOURCES}

curl -L -o "$top/SOURCES/cairn-0.1.2.tar.gz" \
  https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v0.1.2.tar.gz
cp packaging/launcher/cairn "$top/SOURCES/cairn-launcher"
cp packaging/fedora/cairn.spec "$top/SPECS/"

rpmbuild -bb --nodeps --define "_topdir $top" \
  --define "_sourcedir $top/SOURCES" \
  --define "_builddir $top/BUILD" \
  --define "_buildrootdir $top/BUILDROOT" \
  --define "_rpmdir $top/RPMS" \
  "$top/SPECS/cairn.spec"
```

Use `packaging/opensuse/cairn.spec` for the openSUSE package (release starts at
`0` and the spec carries the openSUSE `Group`). Run `rpmbuild` **without**
`--nodeps` on a machine that has the build requirements.

### Gentoo

The ebuild is a source build. It needs a Gentoo host with Portage, plus
`dev-java/maven-bin` and JDK 27. The Maven dependency tree is not yet packaged
in the Gentoo tree, so a build under the default network sandbox will fail
until those dependencies are packaged or a local repository is provided. The
recipe and its hashes have not been run through `emerge`.

```sh
# in an overlay: app-admin/cairn/cairn-0.1.2.ebuild
pkgdev manifest app-admin/cairn
emerge --ask app-admin/cairn
```

### Nix

```sh
nix-build -E '
  let pkgs = import (builtins.fetchTarball {
    url = "https://github.com/NixOS/nixpkgs/archive/nixos-unstable.tar.gz";
  }) {};
  in pkgs.callPackage ./packaging/nix/default.nix {}'
```

The expression uses `maven.buildMavenPackage`; `mvnHash` is pinned to
`sha256-XIlkMX++3m4WLegB/aT1/2K1V4jHE1yAwPquoN6sPuw=`. It builds from the
tag tarball with JDK 27 headless and wraps the launcher so the store JDK is
used at runtime.

## What was verified

- Debian: `dpkg-deb -I` and `dpkg-deb -c` on the `build-deb.sh` artefact,
  and `dpkg-buildpackage -b -us -uc -d` completes from `packaging/`; installed with
  `dpkg --root=<temp> --force-depends` (the temporary root has no Debian JRE
  package, so the declared dependency is forced), then
  `cairn --version`, `cairn --help`, and a boot with
  `--spring.profiles.active=local` where `/actuator/health/readiness`
  returned `{"status":"UP"}`.
- Fedora: `rpm -qpl`, installed with
  `rpm --root=<temp> --nodeps --nosignature` (the package is unsigned), then
  `cairn --version` and `cairn --help`.
- openSUSE: built with the host `rpmbuild` and verified with `rpm -qpl`.
- Nix: `nix-build` completed, `cairn --version` and `cairn --help` ran, and
  the service booted with the local H2 profile and returned readiness `UP`.
- Gentoo: `bash -n` syntax check and hash comparison against the downloaded
  `v0.1.2` tarball. The ebuild was not executed.

## Pending and limits

- No Debian `sbuild`, Fedora `mock`/Koji, OBS or Gentoo Portage build was run.
  The RPMs were built with `rpmbuild` 6.0.1 on Arch and the `.deb` with
  `dpkg-deb` 1.23.11 on Arch, not with each distribution's native builder.
- The RPM runtime dependency is `java-27-openjdk-headless`. Confirm that the
  target Fedora/openSUSE release ships that package name before building
  without `--nodeps`.
- Packages are unsigned. Signing and repository metadata are not part of this
  change.
- No systemd unit is installed. Use the service manager unit from the
  deployment environment and see `docs/OPERATIONS.md`.
- The Gentoo ebuild needs its Maven dependency tree packaged before it can
  enter the tree.
- The Maven Central coordinate `dev.sifr:cairn:0.1.2` is a separate channel and
  is still blocked. It is not produced by any recipe here, and these packages
  do not publish to Central.
