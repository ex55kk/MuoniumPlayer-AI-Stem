# 26.2 Stem · 2026-12-16

由 ex55kk 维护的非官方分支。基于 [MuoniumPlayer Team 的 MuoniumPlayer-multiversion](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c)。保留原有署名与第三方许可证。新增分轨代码采用 Apache-2.0。

## 修改过的上游文件

- `26.2/fabric/build.gradle`
- `26.2/fabric/src/main/java/com/muoniumplayer/MuoniumPlayerMod.java`
- `26.2/gradle.properties`
- `26.2/settings.gradle`
- `26.2/src/main/resources/assets/muonium/lang/en_us.json`
- `26.2/src/main/resources/assets/muonium/lang/zh_cn.json`
- `mpparty-common/src/main/java/com/muoniumplayer/party/MpPartyClient.java`
- `mpparty-common/src/main/java/com/muoniumplayer/party/direct/DirectClient.java`
- `mpparty-common/src/main/java/com/muoniumplayer/party/direct/DirectServer.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/command/MpTextCommands.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/config/MpConfig.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/net/Net.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/platform/MpPlatform.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/room/Room.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/room/RoomManager.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/room/VoteSession.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/AudioPlayer.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/CloudMusic.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/PcmWindowReader.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/ProgressiveMusic.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/screens/ncm/NCMScreen.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/screens/ncm/panels/ControlsBar.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/screens/ncm/panels/TrackMenu.java`
- `muonium-common/src/main/java/repackage/com/jsyn/data/ProgressivePcmSample.java`
- `muonium-common/src/main/java/repackage/processing/sound/SoundFile.java`
- `muonium-common/src/main/java/repackage/processing/sound/VocalMaterialSample.java`

## 新增代码及资源

- `mpparty-common/src/main/java/com/muoniumplayer/party/StemSync.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/room/StemMix.java`
- `mpserver-core/src/main/java/yun/shan/mpsync/room/StemRoom.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/StemCache.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/StemEngine.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/StemGpuInstaller.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/StemMixer.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/ncm/music/StemSettings.java`
- `muonium-common/src/main/java/com/muoniumplayer/core/screens/ncm/StemOverlay.java`
- `muonium-common/src/main/resources/muonium/automix/full_stems.py`
- `muonium-common/src/main/resources/muonium/automix/gpu-windows.txt`
- `muonium-common/src/test/java/com/muoniumplayer/core/ncm/music/StemAudioTest.java`
- `muonium-common/src/test/java/com/muoniumplayer/core/ncm/music/StemGpuInstallerTest.java`
- `muonium-common/src/test/python/test_full_stems.py`
