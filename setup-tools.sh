# Recreate /tmp toolchain if wiped (sandbox is aarch64)
cd /tmp
curl -sL -o jdk.tgz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/aarch64/jdk/hotspot/normal/eclipse" && mkdir -p jdk && tar xzf jdk.tgz -C jdk --strip-components=1
curl -sL -o bt.zip https://dl.google.com/android/repository/build-tools_r34-linux.zip && mkdir -p bt && unzip -qo bt.zip -d bt
curl -sL -o plat.zip https://dl.google.com/android/repository/platform-34-ext7_r03.zip && mkdir -p sdk/platforms && unzip -qo plat.zip -d sdk/platforms
curl -sL -o at.zip https://github.com/lzhiyong/android-sdk-tools/releases/download/37.0.0/android-sdk-tools-static-aarch64.zip && mkdir -p armtools && unzip -qo at.zip -d armtools && chmod +x armtools/build-tools/*
