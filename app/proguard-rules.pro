# ==================== Ресурсы приложения (R$*) ====================
# Динамический поиск через Resources.getIdentifier() в NamelessDeityGame и виджетах
-keep class com.myplayer.app.R$raw { *; }
-keep class com.myplayer.app.R$drawable { *; }
-keep class com.myplayer.app.R$layout { *; }
-keep class com.myplayer.app.R$id { *; }
-keep class com.myplayer.app.R$xml { *; }
-keep class com.myplayer.app.R$string { *; }

# ==================== Enum-классы (сохранение в Prefs и Bluetooth протоколе) ====================
-keepclassmembers enum com.myplayer.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ==================== Компоненты AndroidManifest ====================
-keep public class com.myplayer.app.BakaBackerApp { *; }
-keep public class com.myplayer.app.MainActivity { *; }
-keep public class com.myplayer.app.PlaybackService { *; }
-keep public class com.myplayer.app.PlaybackService$* { *; }
-keep class com.myplayer.app.YandexMusicApi { *; }
-keep class com.myplayer.app.YandexMusicManager { *; }
-keep class com.myplayer.app.YandexAccountInfo { *; }
-keep class com.myplayer.app.YandexPlaylistSummary { *; }
-keep class com.myplayer.app.YandexAccountState { *; }
-keep class com.myplayer.app.YandexMusicClientKt { *; }
-keep class com.myplayer.app.YandexMusicClientKt$* { *; }
-keep class com.myplayer.app.SpotifyApi { *; }
-keep class com.myplayer.app.SpotifyManager { *; }
-keep class com.myplayer.app.SpotifyAccountInfo { *; }
-keep class com.myplayer.app.SpotifyTrackItem { *; }
-keep class com.myplayer.app.SpotifyPlaylistSummary { *; }
-keep class com.myplayer.app.SpotifyConnectPlayback { *; }
-keep class com.myplayer.app.SpotifyAccountState { *; }
-keep class com.myplayer.app.SpotifyClientKt { *; }
-keep class com.myplayer.app.SpotifyClientKt$* { *; }
-keep class com.myplayer.app.SoundCloudApi { *; }
-keep class com.myplayer.app.SoundCloudManager { *; }
-keep class com.myplayer.app.SoundCloudAccountInfo { *; }
-keep class com.myplayer.app.SoundCloudPlaylistSummary { *; }
-keep class com.myplayer.app.SoundCloudAccountState { *; }
-keep class com.myplayer.app.SoundCloudStreamInfo { *; }
-keep class com.myplayer.app.SoundCloudHlsSegment { *; }
-keep class com.myplayer.app.SoundCloudHlsPlaylist { *; }
-keep class com.myplayer.app.SoundCloudClientKt { *; }
-keep class com.myplayer.app.SoundCloudClientKt$* { *; }
-keep class com.myplayer.app.YouTubeMusicApi { *; }
-keep class com.myplayer.app.YouTubeMusicManager { *; }
-keep class com.myplayer.app.YouTubeAccountInfo { *; }
-keep class com.myplayer.app.YouTubePlaylistSummary { *; }
-keep class com.myplayer.app.YouTubeResolvedAudio { *; }
-keep class com.myplayer.app.YouTubeAccountState { *; }
-keep class com.myplayer.app.YouTubeMusicClientKt { *; }
-keep class com.myplayer.app.YouTubeMusicClientKt$* { *; }
-keep public class com.myplayer.app.AlarmRingingActivity { *; }
-keep public class com.myplayer.app.AlarmRingService { *; }
-keep public class com.myplayer.app.AlarmReceiver { *; }
-keep public class com.myplayer.app.PlayerWidgetProvider { *; }
-keep public class com.myplayer.app.PlayerWidgetConfigActivity { *; }
-keep class androidx.core.content.FileProvider { *; }

# ==================== 64-bit Studio DSP Эквалайзер и Media3 ====================
-keep class * extends androidx.media3.common.audio.BaseAudioProcessor { *; }
-keep class androidx.media3.exoplayer.DefaultRenderersFactory { *; }
-keep class androidx.media3.exoplayer.audio.DefaultAudioSink { *; }
-keep class androidx.media3.exoplayer.audio.DefaultAudioSink$Builder { *; }

-keep class com.myplayer.app.StudioEqualizerAudioProcessor { *; }
-keep class com.myplayer.app.StudioDspCore { *; }
-keep class com.myplayer.app.StudioDspCore$* { *; }
-keep class com.myplayer.app.StudioDspConfig { *; }
-keep class com.myplayer.app.StudioBiquad { *; }
-keep class com.myplayer.app.EqualizerManager { *; }
-keep class com.myplayer.app.EqualizerState { *; }
-keep class com.myplayer.app.EqBand { *; }
-keep class com.myplayer.app.StudioEqualizerDspKt { *; }

# ==================== Новые модули: Секретный босс, Виджет, Апдейтер, Онбординг ====================
-keep class com.myplayer.app.NamelessDeityEngine { *; }
-keep class com.myplayer.app.NamelessDeityEngine$* { *; }
-keep class com.myplayer.app.NamelessDeityGameKt { *; }
-keep class com.myplayer.app.NamelessDeityGameKt$* { *; }
-keep class com.myplayer.app.NamelessDeitySecret { *; }
-keep class com.myplayer.app.NamelessDeityStats { *; }
-keep class com.myplayer.app.NamelessDeityStatsStore { *; }
-keep class com.myplayer.app.NamelessDeityAudioManager { *; }
-keep class com.myplayer.app.NamelessDeityRig { *; }
-keep class com.myplayer.app.NamelessDeityVfxAssets { *; }

-keep class com.myplayer.app.DinoGameKt { *; }
-keep class com.myplayer.app.DinoGameKt$* { *; }
-keep class com.myplayer.app.DinoGameEngine { *; }
-keep class com.myplayer.app.DinoGameEngine$* { *; }
-keep class com.myplayer.app.ArcadeSecretSwipeTracker { *; }
-keep class com.myplayer.app.CommunityGamesRegistry { *; }
-keep class com.myplayer.app.CommunityGameMod { *; }
-keep class com.myplayer.app.CommunityGameLaunchParams { *; }
-keep class com.myplayer.app.CommunitySealSumoGameKt { *; }
-keep class com.myplayer.app.CommunitySealSumoGameKt$* { *; }
-keep class com.myplayer.app.CommunityBeatFlightGameKt { *; }
-keep class com.myplayer.app.CommunityBeatFlightGameKt$* { *; }
-keep class com.myplayer.app.CommunitySkyRelayGameKt { *; }
-keep class com.myplayer.app.CommunitySkyRelayGameKt$* { *; }
-keep class com.myplayer.app.CommunityPinballGameKt { *; }
-keep class com.myplayer.app.CommunityPinballGameKt$* { *; }
-keep class com.myplayer.app.CommunityKlondikeGameKt { *; }
-keep class com.myplayer.app.CommunityKlondikeGameKt$* { *; }
-keep class com.myplayer.app.CommunitySpiderGameKt { *; }
-keep class com.myplayer.app.CommunitySpiderGameKt$* { *; }
-keep class com.myplayer.app.CommunityBackgammonGameKt { *; }
-keep class com.myplayer.app.CommunityBackgammonGameKt$* { *; }
-keep class com.myplayer.app.CommunityGoGameKt { *; }
-keep class com.myplayer.app.CommunityGoGameKt$* { *; }

-keep class com.myplayer.app.OnlineRelayClient { *; }
-keep class com.myplayer.app.OnlineRelayClient$* { *; }
-keep class com.myplayer.app.OnlineServerConfig { *; }
-keep class com.myplayer.app.OnlineRoomInfo { *; }
-keep class com.myplayer.app.OnlineRelayClientKt { *; }
-keep class com.myplayer.app.OnlineRelayClientKt$* { *; }

-keep class com.myplayer.app.GlobalLeaderboardManager { *; }
-keep class com.myplayer.app.LeaderboardGame { *; }
-keep class com.myplayer.app.LeaderboardEntry { *; }
-keep class com.myplayer.app.LeaderboardPage { *; }
-keep class com.myplayer.app.LeaderboardAuthState { *; }
-keep class com.myplayer.app.AccountSessionInfo { *; }
-keep class com.myplayer.app.UsernameCheckResult { *; }
-keep class com.myplayer.app.GlobalLeaderboardClientKt { *; }
-keep class com.myplayer.app.GlobalLeaderboardClientKt$* { *; }

-keep class com.myplayer.app.GlobalChatSocketClient { *; }
-keep class com.myplayer.app.GlobalChatMessage { *; }
-keep class com.myplayer.app.GlobalChatScreenKt { *; }
-keep class com.myplayer.app.GlobalChatScreenKt$* { *; }

-keep class com.myplayer.app.PlayerWidgetKt { *; }
-keep class com.myplayer.app.PlayerWidgetKt$* { *; }
-keep class com.myplayer.app.PlayerWidgetUpdater { *; }
-keep class com.myplayer.app.WidgetConfigStore { *; }
-keep class com.myplayer.app.WidgetConfig { *; }
-keep class com.myplayer.app.WidgetColorExtractor { *; }
-keep class com.myplayer.app.WidgetPalette { *; }
-keep class com.myplayer.app.WidgetPreviewState { *; }

-keep class com.myplayer.app.AppUpdaterKt { *; }
-keep class com.myplayer.app.AppUpdaterKt$* { *; }
-keep class com.myplayer.app.AppUpdater { *; }
-keep class com.myplayer.app.AppReleaseInfo { *; }
-keep class com.myplayer.app.AppUpdateVersionUtils { *; }
-keep class com.myplayer.app.UpdateCheckResult { *; }
-keep class com.myplayer.app.UpdateCheckResult$* { *; }

-keep class com.myplayer.app.OnboardingScreenKt { *; }
-keep class com.myplayer.app.OnboardingScreenKt$* { *; }
-keep class com.myplayer.app.OnboardingPrefs { *; }

-keep class com.myplayer.app.EqualizerManagerKt { *; }
-keep class com.myplayer.app.EqualizerManagerKt$* { *; }

-keep class com.myplayer.app.HiFiAudioEngine { *; }
-keep class com.myplayer.app.HiFiAudioEngine$* { *; }
-keep class com.myplayer.app.HiFiAudioEngineKt { *; }
-keep class com.myplayer.app.HiFiAudioEngineKt$* { *; }
-keep class com.myplayer.app.ConnectedAudioDevice { *; }
-keep class com.myplayer.app.HiFiEngineState { *; }

# ==================== Bluetooth мультиплеер и сериализация ====================
-keep class com.myplayer.app.BluetoothDuelManager { *; }
-keep class com.myplayer.app.BluetoothDuelManager$* { *; }
-keep class com.myplayer.app.BtPacket { *; }
-keep class com.myplayer.app.BtPacket$* { *; }
