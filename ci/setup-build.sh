#!/bin/sh
set -eu

sudo=
[ "$(id -u)" -eq 0 ] || sudo=sudo

export DEBIAN_FRONTEND=noninteractive
$sudo apt-get -qq update
$sudo apt-get -qq install -y ca-certificates curl git podman python3 uidmap
