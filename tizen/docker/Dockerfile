FROM eclipse-temurin:11-jdk-jammy
RUN apt-get update && apt-get install -y --no-install-recommends wget zip unzip expect libpython3-dev ca-certificates && rm -rf /var/lib/apt/lists/*
RUN useradd -m tizen
USER tizen
WORKDIR /home/tizen
RUN wget -q https://download.tizen.org/sdk/Installer/tizen-studio_5.5/web-cli_Tizen_Studio_5.5_ubuntu-64.bin -O cli.bin \
 && chmod +x cli.bin && ./cli.bin --accept-license /home/tizen/tizen-studio && rm cli.bin
ENV PATH=/home/tizen/tizen-studio/tools:/home/tizen/tizen-studio/tools/ide/bin:$PATH
