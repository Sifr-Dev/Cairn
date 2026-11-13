Name:           cairn
Version:        0.1.2
Release:        0
Summary:        Tamper-evident artifact provenance registry

License:        MIT
Group:          Productivity/Networking/Other
URL:            https://github.com/Sifr-Dev/Cairn
Source0:        https://github.com/Sifr-Dev/Cairn/archive/refs/tags/v%{version}.tar.gz#/cairn-%{version}.tar.gz
Source1:        cairn-launcher

BuildArch:      noarch
BuildRequires:  java-27-openjdk-devel
BuildRequires:  maven

Requires:       java-27-openjdk-headless

%description
Cairn records append-only, signed attestation chains for build artefacts and
exposes them through an authenticated HTTP API. Entries are immutable once
written, and hybrid ML-DSA-65 (FIPS 204) plus Ed25519 (RFC 8032) signatures
bind each attestation to a registered builder identity.

This package installs the runnable Spring Boot jar and the cairn launcher.
It does not install PostgreSQL, a JWT secret or a systemd unit; see
/usr/share/doc/cairn/docs/OPERATIONS.md before starting the service.

%prep
%autosetup -n Cairn-%{version}

%build
if [ -x /usr/lib/jvm/java-27-openjdk/bin/javac ]; then
    export JAVA_HOME=/usr/lib/jvm/java-27-openjdk
elif [ -x /usr/lib64/jvm/java-27-openjdk/bin/javac ]; then
    export JAVA_HOME=/usr/lib64/jvm/java-27-openjdk
fi
mvn -B -ntp -DskipTests package

%install
install -d %{buildroot}%{_datadir}/java/cairn %{buildroot}%{_bindir} \
    %{buildroot}%{_datadir}/doc/cairn %{buildroot}%{_datadir}/licenses/cairn
install -m 0755 %{SOURCE1} %{buildroot}%{_bindir}/cairn
jar=$(ls target/cairn-*.jar target/cairn.jar 2>/dev/null | grep -v '\.original$' | head -n1)
test -n "$jar"
install -m 0644 "$jar" %{buildroot}%{_datadir}/java/cairn/cairn.jar
install -m 0644 README.md %{buildroot}%{_datadir}/doc/cairn/
if [ -f CHANGELOG.md ]; then
    install -m 0644 CHANGELOG.md %{buildroot}%{_datadir}/doc/cairn/
fi
if [ -d docs ]; then
    cp -pr docs %{buildroot}%{_datadir}/doc/cairn/docs
fi
install -m 0644 LICENSE %{buildroot}%{_datadir}/licenses/cairn/LICENSE

%files
%{_bindir}/cairn
%{_datadir}/java/cairn/cairn.jar
%{_datadir}/doc/cairn
%license %{_datadir}/licenses/cairn/LICENSE

%changelog
* Thu Dec 03 2026 SIFR <mohamedabdullahsalahy@proton.me> - 0.1.2-0
- New upstream release 0.1.2.
- Trust document consolidation, genesis-hash accuracy fix and the Arabic
  deep documents.
- Central release profile and the tag-driven release workflow.

* Thu Dec 03 2026 SIFR <mohamedabdullahsalahy@proton.me> - 0.1.1-0
- Initial openSUSE package for Cairn 0.1.1.
- Install the runnable Spring Boot jar under /usr/share/java/cairn.
