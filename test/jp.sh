#!/bin/zsh
# Dev helper: list members of a Minecraft class. usage: test/jp.sh 121|263|264 <class> [regex]
case $1 in
  121) J=$(ls ~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/1.21.11*/*.jar | grep -v sources | head -1);;
  263) J=~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged-deobf/26.3/minecraft-merged-deobf-26.3.jar;;
  264) J=~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged-deobf/26.4.1/minecraft-merged-deobf-26.4.1.jar;;
esac
JP=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home/bin/javap
if [ -n "$3" ]; then $JP -p -cp "$J" $2 | grep -iE "$3"; else $JP -p -cp "$J" $2; fi
