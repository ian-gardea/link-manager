# Phase 14D distribution review

**2026-12-24 · 042f993ad1 · D02 open · local testing only**

The [14J review](PHASE_14J_REVIEW.md#remediation-decisions) lists evidence
and owner decisions still needed. Neither the workstation trials nor an
x64-only proposal establishes distribution clearance. The draft remains unsent.

The [13B inventory](PHASE_13_PACKAGING.md#source-and-release-checks)
remains the checklist. This record identifies available evidence and gaps.
It does not grant distribution clearance.

## Bundled Java

The [Azul version table](https://docs.azul.com/core/version-search)
matches 8.98.0.201 to 8u514-b01. The
[November 2026 licensing information](https://docs.azul.com/core/tpls/november-2026/zulu8_jdk_tpl.html)
covers the correct update, improving on the October reference in 13B.
The page does not identify msvcp or vcruntime by name. Each staged
runtime/bin contained 49 DLLs with Microsoft company metadata, including
API sets, msvcp140, ucrtbase and vcruntime140. Only x64 included
vcruntime140_1. The local inventory at `target/d-26cc6a4/runtime-dlls.csv`
records names, versions and SHA-256. Metadata alone does not determine rights.

Both runtime readmes match the 13B codes. Retain the matching sources,
patches, build materials and vendor evidence for each archive. Verify
access alongside the eventual downloads before approving release.

### Draft for Azul, unsent

To azul_openjdk@azul.com

Please provide the corresponding source, patches and build instructions for
the following Azul Zulu CA 8.98.0.201 Windows JRE archives, or identify
where the exact matching materials can be obtained.

- zulu8.98.0.201-ca-jre8.0.514-win_i686.zip (`bb9c5256-cf74-4b9c-b2e0-22239a5f93e4`)
- zulu8.98.0.201-ca-jre8.0.514-win_x64.zip (`92af7e4d-12ae-4451-8804-b79c3b85d927`)

We are evaluating distribution of the intact runtimes with a portable
Windows application. Please identify the applicable third-party terms
and required notices for the Microsoft runtime and API-set DLLs in
each archive, including any restrictions on downstream redistribution.

## Launcher

The pinned Launch4j 3.50 workdir contains libgcc.a with GCC 4.8.1
identification and SHA-256
`d7fe47828613875880f2af3d5f31add89096a60d73e70fcaf3e31d33a7f28178`.
The [GCC 4.8.1 exception text](https://raw.githubusercontent.com/gcc-mirror/gcc/releases/gcc-4.8.1/COPYING.RUNTIME)
conditions coverage on applicable notices and the compilation process.
The version string alone cannot verify the prebuilt objects. Obtain
provenance and applicable notices from the Launch4j toolchain provider
or rebuild using documented inputs. Retain the Launch4j header and MinGW
notices. Requalify replacement binaries with fresh IDs and hashes.

Keep the exact application revision, resources and build scripts available
with the release. Review final public documentation and source links again
in 14L. No tag, publication or external correspondence occurred.
