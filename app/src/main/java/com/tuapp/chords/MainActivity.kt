LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    val prefs = getSharedPreferences("rascore_prefs", MODE_PRIVATE)
                    val hasAsset = runCatching { assets.list("")?.contains("example.musicxml") == true }.getOrDefault(false)
                    if (hasAsset && !prefs.getBoolean("seeded_example_v1", false)) {
                        val bytes = assets.open("example.musicxml").readBytes()
                        val (parsed, plainXml) = MusicXmlParser.parseFromBytes(bytes, "example.musicxml")
                        val songsDir = File(filesDir, "songs").apply { mkdirs() }
                        val localFile = File(songsDir, "seed_example.musicxml")
                        localFile.writeText(plainXml)
                        val existing = database.songDao().observeAllSongs().first().find { it.title == "example" }
                        if (existing == null) {
                            database.songDao().insertSong(
                                SongEntity(
                                    title = "example",
                                    composer = parsed.composer,
                                    originalFifths = parsed.originalFifths,
                                    isMinor = parsed.isMinor,
                                    localXmlPath = localFile.absolutePath
                                )
                            )
                        } else {
                            File(existing.localXmlPath).writeText(plainXml)
                        }
                        prefs.edit().putBoolean("seeded_example_v1", true).apply()
                    }
                }
}
