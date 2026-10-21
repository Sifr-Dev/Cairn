{
  lib,
  stdenv,
  fetchurl,
  jdk27_headless,
  maven,
  makeWrapper,
  ...
}:

# Cairn is a Spring Boot service. The Maven dependency tree is fetched through
# a fixed-output derivation by maven.buildMavenPackage, so the actual package
# build stays offline.
maven.buildMavenPackage rec {
  pname = "cairn";
  version = "0.1.2";

  src = fetchurl {
    url = "https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v${version}.tar.gz";
    hash = "sha256-usVuKTfqZ4Wimc5Bes5fIX6ZDoOdAPV+6rrUoVIUVKs=";
  };

  # Fixed-output hash of the Maven dependency repository. To refresh it, run
  # the build with lib.fakeHash and copy the "got" value from the error.
  mvnHash = "sha256-XIlkMX++3m4WLegB/aT1/2K1V4jHE1yAwPquoN6sPuw=";
  mvnJdk = jdk27_headless;
  mvnParameters = "-DskipTests";

  nativeBuildInputs = [ maven makeWrapper ];
  buildInputs = [ jdk27_headless ];

  installPhase = ''
    runHook preInstall

    jar=
    for candidate in target/cairn-*.jar target/cairn.jar; do
      [ -f "$candidate" ] || continue
      case "$candidate" in
        *.original) continue ;;
      esac
      jar="$candidate"
      break
    done
    test -n "$jar"

    install -Dm644 "$jar" "$out/share/java/cairn/cairn.jar"
    install -Dm755 ${../launcher/cairn} "$out/bin/cairn"
    wrapProgram "$out/bin/cairn" \
      --set-default JAVA_HOME ${jdk27_headless} \
      --prefix PATH : ${jdk27_headless}/bin
    install -Dm644 LICENSE "$out/share/doc/cairn/LICENSE"
    install -Dm644 README.md "$out/share/doc/cairn/README.md"
    if [ -f CHANGELOG.md ]; then
      install -Dm644 CHANGELOG.md "$out/share/doc/cairn/CHANGELOG.md"
    fi
    if [ -d docs ]; then
      cp -r docs "$out/share/doc/cairn/docs"
    fi

    runHook postInstall
  '';

  meta = with lib; {
    description = "Tamper-evident artifact provenance registry";
    homepage = "https://github.com/Sifr-Dev/Cairn";
    license = licenses.mit;
    mainProgram = "cairn";
    platforms = platforms.unix;
  };
}
