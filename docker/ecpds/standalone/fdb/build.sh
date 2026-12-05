#!/bin/bash
set -euo pipefail

mkdir -p /src /build /opt/fdb/share/licenses
fetch() {
    local name=$1 url=$2 checksum=$3
    curl --fail --location --retry 3 --connect-timeout 20 --max-time 600 \
        "$url" -o "/src/$name.tar.gz"
    printf '%s  %s\n' "$checksum" "/src/$name.tar.gz" | sha256sum --check -
    mkdir "/src/$name"
    tar -xzf "/src/$name.tar.gz" --strip-components=1 -C "/src/$name"
    printf '%s %s %s\n' "$name" "$checksum" "$url" >> /opt/fdb/share/licenses/sources.txt
    mkdir "/opt/fdb/share/licenses/$name"
    find "/src/$name" -maxdepth 1 -type f \
        \( -iname 'license*' -o -iname 'copying*' -o -iname 'notice*' -o -iname 'authors*' \) \
        -exec cp -t "/opt/fdb/share/licenses/$name" {} +
}

fetch ecbuild https://codeload.github.com/ecmwf/ecbuild/tar.gz/c76294cfb3ce7efecf5b576a2e8c4dbd5dd8767b \
    f660610fded77c02aff6eaaa647637907f56b02dda43633b12f8664554f6a0e5
fetch libaec https://codeload.github.com/MathisRosenhauer/libaec/tar.gz/7204505af7d6635734fc12a38d6bd0a6253c9c6d \
    2695774c3bf2c85d366e8c13524a77057a72e5fab48cf50425cce611dc5ecb0e
fetch eckit https://api.github.com/repos/ecmwf/eckit/tarball/90d0757ef0d9ee5f7be2583541b870d2aedcf8bd \
    937a920a49a406a924f28db1e86346952267e2aef9612accbb9897e0126b46a5
fetch eccodes https://codeload.github.com/ecmwf/eccodes/tar.gz/db8ae04019c19540dcbd7d65c206fcbdf47821da \
    2aef129313fe75e04e49e954845cfae405c11f587d84c0d106e93dca3382c6f2
fetch metkit https://api.github.com/repos/ecmwf/metkit/tarball/09c0757d576f46d45d107cf701838e98c2beefc8 \
    30d3aa0dcb5de228d72ef27730aee37113badd8bae206e80a3ef656adf0240fc
fetch fdb https://api.github.com/repos/ecmwf/fdb/tarball/20e6f1c4b087a578c38d2e1e7defdf1c5edc23f7 \
    fc7b5585a938461f074458bf8d20046d42e880eb52821d1300a4dcfacda7df59

export ecbuild_DIR=/src/ecbuild/cmake
build() {
    local name=$1
    shift
    cmake -S "/src/$name" -B "/build/$name" -G Ninja \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX=/opt/fdb \
        -DCMAKE_INSTALL_LIBDIR=lib -DENABLE_TESTS=OFF "$@"
    cmake --build "/build/$name" --parallel 2
    cmake --install "/build/$name"
}

build libaec -DBUILD_TESTING=OFF
build eckit -DENABLE_MPI=OFF -DENABLE_ECKIT_SQL=OFF -DENABLE_ECKIT_CMD=OFF \
    -DENABLE_ECKIT_GEO=OFF -DENABLE_OPENFAM=OFF -DENABLE_OPENFAM_MOCK=OFF -DENABLE_AEC=OFF
build eccodes -DENABLE_FORTRAN=OFF -DENABLE_PYTHON=OFF -DENABLE_NETCDF=OFF \
    -DENABLE_ECKIT_GEO=OFF -DENABLE_ECCODES_THREADS=ON
build metkit -DENABLE_NETCDF=OFF -DENABLE_ODB=OFF -DENABLE_METKIT_CONFIG=ON \
    -DENABLE_MARS2GRIB=OFF -DENABLE_GRIB2MARS=OFF
build fdb -DENABLE_DAOSFDB=OFF -DENABLE_DUMMY_DAOS=OFF -DENABLE_FAMFDB=OFF \
    -DENABLE_LUSTRE=OFF -DENABLE_RADOSFDB=OFF
find /opt/fdb -type f \( -name '*.a' -o -name '*.la' \) -delete
find /opt/fdb/bin /opt/fdb/lib -type f -exec strip --strip-unneeded {} + 2>/dev/null || true
