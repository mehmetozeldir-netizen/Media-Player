import 'package:file_picker/file_picker.dart';

enum MediaKind { audio, video }

class LocalMedia {
  const LocalMedia({required this.name, required this.path, required this.kind, this.size = 0});
  final String name;
  final String path;
  final MediaKind kind;
  final int size;

  factory LocalMedia.fromPlatformFile(PlatformFile file, MediaKind kind) {
    if (file.path == null) throw ArgumentError('Selected file has no readable local path.');
    return LocalMedia(name: file.name, path: file.path!, kind: kind, size: file.size);
  }
}
