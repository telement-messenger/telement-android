# Element X Android deeplink

<!--- TOC -->

* [Introduction](#introduction)
  * [Supported links](#supported-links)
* [Developer tools](#developer-tools)

<!--- END -->


## Introduction

Element X Android supports deep linking to specific screens in the application. This document explains how to use deep links in Element X Android.

<!-- Telement: Telement claims none of Element's domains or its element:// scheme, so it has no asset links to verify -->

### Supported links

`matrix:` URIs ([MSC2312](https://github.com/matrix-org/matrix-spec-proposals/pull/2312)):
> matrix:r/element-android:matrix.org

Release builds also open Telement Desktop's deep links to a room or a user, on Telement's own scheme:
> dev.hloth.telement:/#/room/#element-android:matrix.org
> dev.hloth.telement:/#/user/@alice:matrix.org

## Developer tools

Scripts to trigger links are available in `./tools/adb/deeplink_*.sh`.
