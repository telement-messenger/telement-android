# Copyright 2026 Viktor Shchelochkov
#
# SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Everything that a release is built with
FROM docker.io/library/eclipse-temurin:21-jdk-noble@sha256:94b1944cddd1829ecf6adec6f7b0dd9eb8727320d91309cf053ee9429baf5630

ENV ANDROID_HOME=/opt/android
RUN apt-get update && apt-get install -y --no-install-recommends git unzip && rm -rf /var/lib/apt/lists/*

# sdkmanager can't install a given revision of a platform. The build needs the platform's package.xml, which only
# sdkmanager writes, and checks that platform-tools has one
COPY tools.sha256 platform.xml /tmp/
RUN cd /tmp \
    && curl --proto '=https' -fsSLO https://dl.google.com/android/repository/platform-37.1_r01.zip \
    && curl --proto '=https' -fsSLO https://dl.google.com/android/repository/build-tools_r36_linux.zip \
    && sha256sum --check --strict tools.sha256 \
    && mkdir -p "$ANDROID_HOME/platforms" "$ANDROID_HOME/build-tools" "$ANDROID_HOME/platform-tools" \
    && unzip -q platform-37.1_r01.zip -d platform && mv platform/* "$ANDROID_HOME/platforms/android-37.1" \
    && unzip -q build-tools_r36_linux.zip -d tools && mv tools/* "$ANDROID_HOME/build-tools/36.0.0" \
    && mv platform.xml "$ANDROID_HOME/platforms/android-37.1/package.xml" \
    && touch "$ANDROID_HOME/platform-tools/package.xml" \
    && rm -r platform tools ./*.zip tools.sha256

COPY in-container.sh /
