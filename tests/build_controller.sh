#!/bin/sh

set -e

current_dir=$PWD

cd $(dirname $0)

#install maven and JDK11 on the Gate since they are not there by default
which mvn >/dev/null || ./installMavenUbuntu.sh
cd ../

#build controller, source JDK_JAVA_OPTIONS to remove illegal reflective acces warnings introduced by Java11
. "$current_dir"/reflectwarn.sh
if [ $# -eq 0 ]; then
    mvn clean install -B -q -s tests/odl_settings.xml -Pq
else
    echo "Path for ODL setting file " $1
    mvn clean install -B -q -s $1 -Pq
fi
#patch Karaf exec for the same reason at runtime and also to have the possibility to use alternative ports
./karaf/target/assembly/ressources/post_install_for_tests.sh

# Copy the freshly built and patched karaf assembly to all variants.
# This must happen AFTER mvn install and post_install_for_tests.sh so that
# all copies receive the updated jars and port-templating patches.
if [ "$USE_LIGHTY" != "True" ]; then
    for suffix in 121 221 71 oc200 _hybrid _sbi1 _sbi2; do
        rm -rf "karaf$suffix"
        cp -r karaf "karaf$suffix"
    done
fi

#build Lighty if needed
if [ "$USE_LIGHTY" = "True" ]; then
    cd lighty
    ./build.sh
fi
