import 'dart:io';
import 'dart:convert';
import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:just_audio_background/just_audio_background.dart';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:just_audio/just_audio.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:video_player/video_player.dart';
import '../models/local_media.dart';
import '../widgets/ad_banner.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, this.adsEnabled = false});
  final bool adsEnabled;
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  final AudioPlayer _audio = AudioPlayer();
  final List<LocalMedia> _songs = [];
  final List<LocalMedia> _videos = [];
  final Set<String> _favorites = <String>{};
  final Map<String, List<String>> _playlists = <String, List<String>>{};
  bool _isScanning = false;
  static const MethodChannel _mediaChannel = MethodChannel('media_player/media_scan');
  int _tab = 0;
  int _songIndex = -1;
  bool _shuffle = false;
  LoopMode _repeat = LoopMode.off;
  String? _lastAudioPath;
  String? _lastVideoPath;
  VideoPlayerController? _video;

  @override
  void initState() {
    super.initState();
    _initializeLibrary();
    _audio.playerStateStream.listen((state) {
      if (state.processingState == ProcessingState.completed && _repeat == LoopMode.off) _playNext();
    });
  }

  Future<void> _initializeLibrary() async {
    await _restoreLastFiles();
    await _scanMedia();
  }

  Future<void> _restoreLastFiles() async {
    final prefs = await SharedPreferences.getInstance();
    if (!mounted) return;
    setState(() {
      _lastAudioPath = prefs.getString('last_audio');
      _lastVideoPath = prefs.getString('last_video');
      _favorites.addAll(prefs.getStringList('favorites') ?? <String>[]);
      final raw = prefs.getString('playlists');
      if (raw != null) { try { final decoded = jsonDecode(raw) as Map<String, dynamic>; _playlists.addAll(decoded.map((k, v) => MapEntry(k, List<String>.from(v as List)))); } catch (_) {} }
      final rawSongs = prefs.getString('media_songs');
      final rawVideos = prefs.getString('media_videos');
      if (rawSongs != null) { try { _songs.addAll((jsonDecode(rawSongs) as List).map((e) => LocalMedia(name: e['name'] as String, path: e['path'] as String, kind: MediaKind.audio, size: e['size'] as int? ?? 0)).where((e) => File(e.path).existsSync())); } catch (_) {} }
      if (rawVideos != null) { try { _videos.addAll((jsonDecode(rawVideos) as List).map((e) => LocalMedia(name: e['name'] as String, path: e['path'] as String, kind: MediaKind.video, size: e['size'] as int? ?? 0)).where((e) => File(e.path).existsSync())); } catch (_) {} }
    });
    if (_lastAudioPath != null) { final i = _songs.indexWhere((e) => e.path == _lastAudioPath); if (i >= 0) { try { await _audio.setAudioSource(AudioSource.file(_songs[i].path, tag: MediaItem(id: _songs[i].path, title: _songs[i].name, album: 'Media Player'))); if (mounted) setState(() => _songIndex = i); } catch (_) {} } }
  }

  @override
  void dispose() {
    _audio.dispose();
    _video?.dispose();
    super.dispose();
  }

  Future<void> _pickAudio() async {
    final result = await FilePicker.platform.pickFiles(type: FileType.audio, allowMultiple: true);
    if (result == null) return;
    final added = <LocalMedia>[];
    for (final file in result.files) {
      if (file.path == null) continue;
      final item = LocalMedia.fromPlatformFile(file, MediaKind.audio);
      if (!_songs.any((song) => song.path == item.path)) added.add(item);
    }
    if (!mounted) return;
    setState(() => _songs.addAll(added));
    await _saveLibrary();
    if (added.isNotEmpty && _songIndex == -1) await _playSong(_songs.length - added.length);
  }

  Future<void> _pickVideo() async {
    final result = await FilePicker.platform.pickFiles(type: FileType.video, allowMultiple: true);
    if (result == null) return;
    final added = <LocalMedia>[];
    for (final file in result.files) {
      if (file.path == null) continue;
      final item = LocalMedia.fromPlatformFile(file, MediaKind.video);
      if (!_videos.any((video) => video.path == item.path)) added.add(item);
    }
    if (mounted) setState(() => _videos.addAll(added));
    await _saveLibrary();
  }

  Future<void> _playSong(int index) async {
    if (index < 0 || index >= _songs.length) return;
    try {
      await _audio.setAudioSource(AudioSource.file(_songs[index].path, tag: MediaItem(id: _songs[index].path, title: _songs[index].name, album: 'Media Player')));
      if (!mounted) return;
      setState(() { _songIndex = index; _lastAudioPath = _songs[index].path; _tab = 0; });
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('last_audio', _songs[index].path);
      await _audio.play();
    } catch (error) {
      _message('Müzik açılamadı: $error');
    }
  }

  Future<void> _playNext() async {
    if (_songs.isEmpty) return;
    final next = _shuffle ? DateTime.now().microsecondsSinceEpoch % _songs.length : (_songIndex + 1) % _songs.length;
    await _playSong(next);
  }

  Future<void> _playPrevious() async {
    if (_songs.isEmpty) return;
    await _playSong(_songIndex <= 0 ? _songs.length - 1 : _songIndex - 1);
  }

  Future<void> _cycleRepeat() async {
    final next = _repeat == LoopMode.off ? LoopMode.all : _repeat == LoopMode.all ? LoopMode.one : LoopMode.off;
    await _audio.setLoopMode(next);
    if (mounted) setState(() => _repeat = next);
  }

  Future<void> _openVideo(LocalMedia item) async {
    await _video?.dispose();
    final controller = VideoPlayerController.file(File(item.path));
    try {
      await controller.initialize();
      if (!mounted) { await controller.dispose(); return; }
      setState(() { _video = controller; _lastVideoPath = item.path; _tab = 1; });
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString('last_video', item.path);
      await controller.play();
    } catch (error) {
      await controller.dispose();
      _message('Video açılamadı: $error');
    }
  }


  Future<void> _saveLibrary() async {
    final prefs = await SharedPreferences.getInstance();
    String encode(List<LocalMedia> list) => jsonEncode(list.map((e) => {'name': e.name, 'path': e.path, 'size': e.size}).toList());
    await prefs.setString('media_songs', encode(_songs));
    await prefs.setString('media_videos', encode(_videos));
    await prefs.setStringList('favorites', _favorites.toList());
    await prefs.setString('playlists', jsonEncode(_playlists));
  }

  Future<void> _scanMedia() async {
    if (_isScanning) return;
    if (mounted) setState(() => _isScanning = true);
    try {
      if (Platform.isAndroid) {
        final a = await Permission.audio.request();
        final v = await Permission.videos.request();
        if (!a.isGranted && !v.isGranted) { _message('Medya taraması için erişim izni gerekli.'); return; }
      }
      final rows = await _mediaChannel.invokeMethod<List<dynamic>>('scanMedia');
      if (rows == null) return;
      final audio = <LocalMedia>[];
      final video = <LocalMedia>[];
      for (final row in rows) {
        final data = Map<String, dynamic>.from(row as Map);
        final path = data['path'] as String?;
        if (path == null || path.isEmpty) continue;
        final kind = data['kind'] == 'video' ? MediaKind.video : MediaKind.audio;
        final item = LocalMedia(name: data['name'] as String? ?? path.split(Platform.pathSeparator).last, path: path, kind: kind, size: data['size'] as int? ?? 0);
        (kind == MediaKind.audio ? audio : video).add(item);
      }
      if (!mounted) return;
      setState(() { _songs..clear()..addAll(audio); _videos..clear()..addAll(video); });
      await _saveLibrary();
      _message(audio.length.toString() + ' müzik ve ' + video.length.toString() + ' video bulundu.');
    } on PlatformException catch (e) {
      _message('Tarama hatası: ' + (e.message ?? e.code));
    } catch (e) {
      _message('Medya taraması başarısız: ' + e.toString());
    } finally {
      if (mounted) setState(() => _isScanning = false);
    }
  }

  Future<void> _toggleFavorite(int index) async {
    final path = _songs[index].path;
    setState(() { if (!_favorites.add(path)) _favorites.remove(path); });
    await _saveLibrary();
  }

  Future<void> _createPlaylist() async {
    final c = TextEditingController();
    final name = await showDialog<String>(context: context, builder: (context) => AlertDialog(
      title: const Text('Yeni çalma listesi'),
      content: TextField(controller: c, autofocus: true, decoration: const InputDecoration(labelText: 'Liste adı')),
      actions: [TextButton(onPressed: () => Navigator.pop(context), child: const Text('İptal')), FilledButton(onPressed: () => Navigator.pop(context, c.text.trim()), child: const Text('Oluştur'))],
    ));
    c.dispose();
    if (name == null || name.isEmpty || _playlists.containsKey(name)) return;
    setState(() => _playlists[name] = <String>[]);
    await _saveLibrary();
  }

  Future<void> _choosePlaylist(int index) async {
    if (_playlists.isEmpty) { await _createPlaylist(); if (_playlists.isEmpty) return; }
    final name = await showDialog<String>(context: context, builder: (context) => SimpleDialog(
      title: const Text('Çalma listesi seç'),
      children: _playlists.keys.map((n) => SimpleDialogOption(onPressed: () => Navigator.pop(context, n), child: Text(n))).toList(),
    ));
    if (name == null) return;
    setState(() { final list = _playlists[name]!; if (!list.contains(_songs[index].path)) list.add(_songs[index].path); });
    await _saveLibrary();
    _message('Çalma listesine eklendi.');
  }

  void _showFavorites() {
    _showTrackList('Favoriler', _songs.where((e) => _favorites.contains(e.path)).toList());
  }

  void _showPlaylists() {
    showModalBottomSheet<void>(context: context, builder: (context) => SafeArea(child: ListView(shrinkWrap: true, children: [
      const ListTile(title: Text('Çalma listelerim')),
      ..._playlists.entries.map((entry) => ListTile(
        title: Text(entry.key), subtitle: Text(entry.value.length.toString() + ' parça'),
        onTap: () { Navigator.pop(context); _showTrackList(entry.key, _songs.where((e) => entry.value.contains(e.path)).toList()); },
        trailing: IconButton(icon: const Icon(Icons.delete_outline), onPressed: () async { setState(() => _playlists.remove(entry.key)); await _saveLibrary(); if (context.mounted) Navigator.pop(context); }),
      )),
    ])));
  }

  void _showTrackList(String title, List<LocalMedia> items) {
    showModalBottomSheet<void>(context: context, isScrollControlled: true, builder: (context) => SafeArea(child: SizedBox(
      height: MediaQuery.of(context).size.height * .65,
      child: ListView(children: [
        ListTile(title: Text(title, style: const TextStyle(fontWeight: FontWeight.bold))),
        if (items.isEmpty) const ListTile(title: Text('Bu listede parça yok.')),
        ...items.map((item) => ListTile(leading: const Icon(Icons.music_note), title: Text(item.name), onTap: () {
          final i = _songs.indexWhere((e) => e.path == item.path);
          Navigator.pop(context);
          if (i >= 0) _playSong(i);
        })),
      ]),
    )));
  }

  void _message(String value) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(value)));
  }

  String _duration(Duration d) {
    final h = d.inHours;
    final m = d.inMinutes.remainder(60).toString().padLeft(2, '0');
    final s = d.inSeconds.remainder(60).toString().padLeft(2, '0');
    return h > 0 ? '$h:$m:$s' : '$m:$s';
  }

  String _size(int bytes) {
    if (bytes < 1024) return '$bytes B';
    if (bytes < 1024 * 1024) return '${(bytes / 1024).toStringAsFixed(1)} KB';
    return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('Media Player', style: TextStyle(fontWeight: FontWeight.w800)),
      actions: [
        IconButton(tooltip: 'Ara', onPressed: _search, icon: const Icon(Icons.search)),
        IconButton(tooltip: 'Ayarlar', onPressed: _settings, icon: const Icon(Icons.settings_outlined)),
      ],
    ),
    body: Column(children: [
      const SizedBox(height: 12),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        child: SegmentedButton<int>(
          segments: const [
            ButtonSegment(value: 0, label: Text('Müzikler'), icon: Icon(Icons.music_note)),
            ButtonSegment(value: 1, label: Text('Videolar'), icon: Icon(Icons.video_library_outlined)),
            ButtonSegment(value: 2, label: Text('Kitaplığım'), icon: Icon(Icons.library_music_outlined)),
          ],
          selected: {_tab},
          onSelectionChanged: (value) => setState(() => _tab = value.first),
        ),
      ),
      const SizedBox(height: 8),
      Expanded(child: _tab == 0 ? _musicView() : _tab == 1 ? _videoView() : _libraryView()),
    ]),
    bottomNavigationBar: Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (_songIndex >= 0) _miniPlayer(),
        if (widget.adsEnabled) const AdBanner(),
      ],
    ),
  );

  Widget _header(String title, String subtitle, IconData icon) => Padding(
    padding: const EdgeInsets.fromLTRB(18, 14, 18, 8),
    child: Row(children: [
      Icon(icon, color: Colors.red, size: 25),
      const SizedBox(width: 10),
      Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(title, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
        Text(subtitle, style: TextStyle(color: Colors.grey.shade600, fontSize: 12)),
      ])),
    ]),
  );

  Widget _empty(IconData icon, String title, String detail, String button, VoidCallback action) => Center(
    child: Padding(padding: const EdgeInsets.all(28), child: Column(mainAxisSize: MainAxisSize.min, children: [
      Icon(icon, size: 72, color: Colors.black26),
      const SizedBox(height: 16),
      Text(title, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
      const SizedBox(height: 8),
      Text(detail, textAlign: TextAlign.center, style: TextStyle(color: Colors.grey.shade600)),
      const SizedBox(height: 18),
      FilledButton.icon(onPressed: action, icon: const Icon(Icons.folder_open), label: Text(button)),
    ])),
  );

  Widget _musicView() => Column(children: [
    _header('Müzik kitaplığı', '${_songs.length} parça', Icons.queue_music),
    Expanded(child: _songs.isEmpty
      ? _empty(Icons.headphones, 'Henüz müzik eklenmedi', 'Telefonundan bir veya birden fazla ses dosyası seç.', 'Müzik seç', _pickAudio)
      : ListView.builder(
          itemCount: _songs.length,
          itemBuilder: (context, index) {
            final item = _songs[index];
            final active = index == _songIndex;
            return ListTile(
              leading: CircleAvatar(
                backgroundColor: active ? Colors.red.shade50 : Colors.grey.shade200,
                child: Icon(Icons.music_note, color: active ? Colors.red : Colors.black54),
              ),
              title: Text(item.name, maxLines: 1, overflow: TextOverflow.ellipsis,
                style: TextStyle(fontWeight: active ? FontWeight.bold : FontWeight.w500)),
              subtitle: Text(_size(item.size)),
              trailing: IconButton(icon: const Icon(Icons.more_vert), onPressed: () => _songMenu(index)),
              onTap: () => _playSong(index),
            );
          },
        )),
    Padding(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
      child: SizedBox(width: double.infinity, child: FilledButton.icon(onPressed: _pickAudio, icon: const Icon(Icons.add), label: const Text('Müzik ekle'))),
    ),
  ]);

  Widget _videoView() {
    final controller = _video;
    return Column(children: [
      _header('Video kitaplığı', '${_videos.length} video', Icons.video_library),
      if (controller?.value.isInitialized == true)
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 0, 12, 8),
          child: ClipRRect(
            borderRadius: BorderRadius.circular(14),
            child: AspectRatio(
              aspectRatio: controller!.value.aspectRatio,
              child: Stack(alignment: Alignment.bottomCenter, children: [
                VideoPlayer(controller),
                VideoProgressIndicator(controller, allowScrubbing: true, padding: const EdgeInsets.only(bottom: 8)),
                Center(child: IconButton.filledTonal(
                  onPressed: () => setState(() => controller.value.isPlaying ? controller.pause() : controller.play()),
                  iconSize: 38, icon: Icon(controller.value.isPlaying ? Icons.pause : Icons.play_arrow),
                )),
                Positioned(right: 8, top: 8, child: IconButton.filledTonal(onPressed: _fullscreen, icon: const Icon(Icons.fullscreen))),
              ]),
            ),
          ),
        ),
      Expanded(child: _videos.isEmpty
        ? _empty(Icons.movie_outlined, 'Henüz video eklenmedi', 'Telefonundan bir veya birden fazla video dosyası seç.', 'Video seç', _pickVideo)
        : ListView.builder(
            itemCount: _videos.length,
            itemBuilder: (context, index) {
              final item = _videos[index];
              return ListTile(
                leading: Container(width: 58, height: 42, decoration: BoxDecoration(color: Colors.grey.shade200, borderRadius: BorderRadius.circular(8)),
                  child: const Icon(Icons.play_circle_outline, color: Colors.black54)),
                title: Text(item.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                subtitle: Text(_size(item.size)),
                onTap: () => _openVideo(item),
              );
            },
          )),
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
        child: SizedBox(width: double.infinity, child: FilledButton.icon(onPressed: _pickVideo, icon: const Icon(Icons.add), label: const Text('Video ekle'))),
      ),
    ]);
  }

  Widget _libraryView() => ListView(padding: const EdgeInsets.all(16), children: [
    _header('Kitaplığım', 'Kişisel medya alanın', Icons.library_music),
    ListTile(leading: const Icon(Icons.favorite, color: Colors.red), title: const Text('Favoriler'), subtitle: Text(_favorites.length.toString() + ' parça'), onTap: _showFavorites),
    ListTile(leading: const Icon(Icons.playlist_play, color: Colors.red), title: const Text('Çalma listeleri'), subtitle: Text(_playlists.length.toString() + ' liste'), onTap: _showPlaylists),
    ListTile(leading: const Icon(Icons.playlist_add, color: Colors.red), title: const Text('Yeni çalma listesi'), onTap: _createPlaylist),
    ListTile(leading: const Icon(Icons.refresh, color: Colors.red), title: const Text('Cihazı yeniden tara'), subtitle: Text(_isScanning ? 'Taranıyor...' : 'Müzik ve videoları tara'), onTap: _isScanning ? null : _scanMedia),
    _libraryTile(Icons.history, 'Son müzik', _lastAudioPath?.split(Platform.pathSeparator).last ?? 'Yok'),
    _libraryTile(Icons.video_file_outlined, 'Son video', _lastVideoPath?.split(Platform.pathSeparator).last ?? 'Yok'),
  ]);

  Widget _libraryTile(IconData icon, String title, String subtitle) => Card(
    elevation: 0, margin: const EdgeInsets.only(bottom: 8),
    child: ListTile(leading: Icon(icon, color: Colors.red), title: Text(title), subtitle: Text(subtitle)),
  );

  Widget _miniPlayer() => SafeArea(child: Material(
    elevation: 8, color: Colors.white,
    child: StreamBuilder<PlayerState>(
      stream: _audio.playerStateStream,
      builder: (context, snapshot) {
        final playing = snapshot.data?.playing ?? false;
        return Column(mainAxisSize: MainAxisSize.min, children: [
          StreamBuilder<Duration>(
            stream: _audio.positionStream,
            builder: (context, snap) {
              final duration = _audio.duration ?? Duration.zero;
              final position = snap.data ?? Duration.zero;
              return Slider(
                min: 0, max: duration.inMilliseconds > 0 ? duration.inMilliseconds.toDouble() : 1,
                value: position.inMilliseconds.clamp(0, duration.inMilliseconds > 0 ? duration.inMilliseconds : 1).toDouble(),
                onChanged: (value) => _audio.seek(Duration(milliseconds: value.round())),
              );
            },
          ),
          ListTile(
            dense: true,
            leading: const Icon(Icons.music_note, color: Colors.red),
            title: Text(_songs[_songIndex].name, maxLines: 1, overflow: TextOverflow.ellipsis),
            subtitle: StreamBuilder<Duration>(
              stream: _audio.positionStream,
              builder: (context, snap) => Text('${_duration(snap.data ?? Duration.zero)} / ${_duration(_audio.duration ?? Duration.zero)}'),
            ),
            trailing: Wrap(children: [
              IconButton(tooltip: 'Önceki', onPressed: _playPrevious, icon: const Icon(Icons.skip_previous)),
              IconButton(
                tooltip: playing ? 'Duraklat' : 'Oynat',
                onPressed: () => playing ? _audio.pause() : _audio.play(),
                icon: Icon(playing ? Icons.pause_circle_filled : Icons.play_circle_fill, size: 34),
              ),
              IconButton(tooltip: 'Sonraki', onPressed: _playNext, icon: const Icon(Icons.skip_next)),
            ]),
          ),
          Row(mainAxisAlignment: MainAxisAlignment.end, children: [
            IconButton(onPressed: () => setState(() => _shuffle = !_shuffle), color: _shuffle ? Colors.red : null, icon: const Icon(Icons.shuffle)),
            IconButton(
              onPressed: _cycleRepeat,
              color: _repeat != LoopMode.off ? Colors.red : null,
              icon: Icon(_repeat == LoopMode.one ? Icons.repeat_one : Icons.repeat),
            ),
          ]),
        ]);
      },
    ),
  ));

  void _songMenu(int index) {
    showModalBottomSheet<void>(context: context, builder: (context) => SafeArea(child: Wrap(children: [
      ListTile(leading: const Icon(Icons.play_arrow), title: const Text('Şimdi oynat'), onTap: () { Navigator.pop(context); _playSong(index); }),
      ListTile(leading: Icon(_favorites.contains(_songs[index].path) ? Icons.favorite : Icons.favorite_border), title: Text(_favorites.contains(_songs[index].path) ? 'Favorilerden çıkar' : 'Favorilere ekle'), onTap: () { Navigator.pop(context); _toggleFavorite(index); }),
      ListTile(leading: const Icon(Icons.playlist_add), title: const Text('Çalma listesine ekle'), onTap: () { Navigator.pop(context); _choosePlaylist(index); }),
      ListTile(leading: const Icon(Icons.delete_outline), title: const Text('Listeden kaldır'), onTap: () {
        Navigator.pop(context);
        setState(() { _songs.removeAt(index); if (_songIndex == index) _songIndex = -1; else if (_songIndex > index) _songIndex--; });
      }),
    ])));
  }

  void _search() {
    showSearch(context: context, delegate: _MediaSearchDelegate(
      songs: _songs, videos: _videos, onSong: _playSong, onVideo: _openVideo,
    ));
  }

  void _settings() {
    showModalBottomSheet<void>(context: context, builder: (context) => const SafeArea(
      child: Padding(padding: EdgeInsets.all(20), child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text('Ayarlar', style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold)),
        ListTile(leading: Icon(Icons.info_outline), title: Text('Media Player'), subtitle: Text('Yerel müzik ve video oynatıcı')),
        ListTile(leading: Icon(Icons.privacy_tip_outlined), title: Text('Gizlilik'), subtitle: Text('Reklamlar yayın öncesi gizlilik ve izin ayarları gerektirir.')),
        ListTile(leading: Icon(Icons.tune), title: Text('Sürüm'), subtitle: Text('1.0.0 - Geliştirme sürümü')),
      ])),
    ));
  }

  Future<void> _fullscreen() async {
    final controller = _video;
    if (controller == null || !controller.value.isInitialized) return;
    await Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => _FullscreenVideo(controller: controller)));
  }
}

class _FullscreenVideo extends StatefulWidget {
  const _FullscreenVideo({required this.controller});
  final VideoPlayerController controller;
  @override
  State<_FullscreenVideo> createState() => _FullscreenVideoState();
}

class _FullscreenVideoState extends State<_FullscreenVideo> {
  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Colors.black,
    body: Center(child: AspectRatio(
      aspectRatio: widget.controller.value.aspectRatio,
      child: Stack(alignment: Alignment.bottomCenter, children: [
        VideoPlayer(widget.controller),
        VideoProgressIndicator(widget.controller, allowScrubbing: true),
        Center(child: IconButton.filledTonal(
          onPressed: () => setState(() => widget.controller.value.isPlaying ? widget.controller.pause() : widget.controller.play()),
          iconSize: 44, icon: Icon(widget.controller.value.isPlaying ? Icons.pause : Icons.play_arrow),
        )),
        Positioned(top: 24, right: 12, child: IconButton(color: Colors.white, onPressed: () => Navigator.pop(context), icon: const Icon(Icons.close))),
      ]),
    )),
  );
}

class _MediaSearchDelegate extends SearchDelegate<void> {
  _MediaSearchDelegate({required this.songs, required this.videos, required this.onSong, required this.onVideo});
  final List<LocalMedia> songs;
  final List<LocalMedia> videos;
  final Future<void> Function(int) onSong;
  final Future<void> Function(LocalMedia) onVideo;

  @override
  List<Widget>? buildActions(BuildContext context) => [IconButton(onPressed: () => query = '', icon: const Icon(Icons.clear))];
  @override
  Widget? buildLeading(BuildContext context) => IconButton(onPressed: () => close(context, null), icon: const Icon(Icons.arrow_back));
  @override
  Widget buildResults(BuildContext context) => _results(context);
  @override
  Widget buildSuggestions(BuildContext context) => _results(context);

  Widget _results(BuildContext context) {
    final q = query.toLowerCase();
    final audioResults = songs.indexed.where((entry) => entry.$2.name.toLowerCase().contains(q)).toList();
    final videoResults = videos.where((item) => item.name.toLowerCase().contains(q)).toList();
    return ListView(children: [
      ...audioResults.map((entry) => ListTile(leading: const Icon(Icons.music_note), title: Text(entry.$2.name), onTap: () { close(context, null); onSong(entry.$1); })),
      ...videoResults.map((item) => ListTile(leading: const Icon(Icons.movie), title: Text(item.name), onTap: () { close(context, null); onVideo(item); })),
    ]);
  }
}
