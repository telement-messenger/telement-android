#!/usr/bin/env bash

# Copyright 2026 Viktor Shchelochkov
#
# SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Usage: build.sh [<tag or commit>] [<output directory>]
# Builds a release's files from git, the APKs unsigned, in the container of the Dockerfile here, with docker or podman
# (CONTAINER picks one). The same commit gives the same files, byte for byte, on any machine.
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
repository=$(git -C "$here" rev-parse --show-toplevel)
commit=$(git -C "$repository" rev-parse --verify "${1:-HEAD}^{commit}")
mkdir -p "${2:-$repository/build/releases/$commit}"
output=$(cd "${2:-$repository/build/releases/$commit}" && pwd -P)
container=${CONTAINER:-$(command -v docker > /dev/null && echo docker || echo podman)}

# The machine's and the clone's git settings would change the line endings and modes of the source, or run Git LFS
export GIT_ATTR_NOSYSTEM=1
source_of() {
    git -C "$repository" -c core.autocrlf=false -c core.attributesFile=/dev/null -c tar.umask=0022 \
        -c filter.lfs.process= -c filter.lfs.required=false archive "$1"
}

# The container is the commit's own
context=$(mktemp -d)
trap 'rm -rf "$context"' EXIT
source_of "$commit:telement/reproducible" | tar -x -C "$context"
"$container" build --platform linux/amd64 --tag telement-android-release "$context"

# The compiler splits its work by the number of processors, so it sees four on every machine
source_of "$commit" | "$container" run --rm --interactive --platform linux/amd64 --security-opt label=disable \
    --env COMMIT="$commit" --env TZ=UTC --env LC_ALL=C.UTF-8 --env JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4 \
    --volume "$output:/out" telement-android-release bash /in-container.sh
echo "Built $commit into $output"
