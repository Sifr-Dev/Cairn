# Copyright 2026 SIFR
# Distributed under the terms of the MIT License.

EAPI=8

inherit java-pkg-2

DESCRIPTION="Tamper-evident artifact provenance registry"
HOMEPAGE="https://github.com/Sifr-Dev/Cairn"
SRC_URI="https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v${PV}.tar.gz -> ${P}.tar.gz"

S="${WORKDIR}/Cairn-${PV}"

LICENSE="MIT"
SLOT="0"
KEYWORDS="~amd64"
IUSE=""

BDEPEND="dev-java/maven-bin"
DEPEND=">=virtual/jdk-27"
RDEPEND=">=virtual/jre-27"

# Maven resolves the Spring Boot dependency tree from Maven Central at build
# time. A Gentoo package needs those dependencies packaged (or a pre-populated
# local repository) before this ebuild can run under the network sandbox; see
# packaging/README.md.
src_compile() {
	mvn -B -ntp -DskipTests package || die "maven package failed"
}

src_install() {
	insinto /usr/share/java/cairn
	newins "target/cairn-${PV}.jar" cairn.jar

	dobin "${FILESDIR}"/cairn

	dodoc README.md
	if [[ -f CHANGELOG.md ]]; then
		dodoc CHANGELOG.md
	fi
	docinto docs
	dodoc docs/*.md
	docinto docs/ar
	dodoc docs/ar/*.md
}
