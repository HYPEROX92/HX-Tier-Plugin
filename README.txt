BUILD (needs JDK 25 and internet)
1. Install IntelliJ IDEA and open this folder. Set the project and Gradle JDK to 25.
2. Gradle panel > Tasks > build > build   (or in a terminal with Gradle 9.1+: gradle build)
3. Copy build/libs/Duels.jar into your server's plugins folder and restart.

SETUP (as OP)
1. /setlobby at your spawn.
2. /gamemode creative, go to each arena, stand on the spot, run:
   Sword:    /seta1splayer1spawn  /seta1splayer2spawn   (a1..a5)
   End Game: /seta1cplayer1spawn  /seta1cplayer2spawn   (a1..a5)
   An arena works only when both spawns are set. Face the direction players should look.
   Keep arenas at least 250 blocks apart (End Game) and not in the Nether (anchors must explode).

PLAYER COMMANDS
/duel <player> <sword|endgame>, /duel accept, /duel deny, /msg, /r, /leavequeue
