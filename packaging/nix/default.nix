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
  version = "0.1.1";

  src = fetchurl {
    url = "https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v${version}.tar.gz";
    hash = "sha256-a6US1lUTOq9u1A3T6GVutmfpClzIawXy2sIguVv0BJw=";
  };

  # Fill this from the "got: sha256-..." value printed by the first
  # `nix-build` (see packaging/README.md).
  mvnHash = lib.fakeHash;
  mvnJdk = jdk27_headless;
  mvnParameters = "-DskipTests";

  nativeBuildInputs = [ maven makeWrapper ];
  buildInputs = [ jdk27_headless ];

  installPhase = ''
    runHook preInstall

    jar=$(ls target/cairn-*.jar target/cairn.jar 2>/dev/null \
      | grep -v '\.original$' | head -n1)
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
