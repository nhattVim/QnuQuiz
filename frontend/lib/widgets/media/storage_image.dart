import 'package:flutter/material.dart';
import 'package:frontend/services/storage_url.dart';

/// Resolves private R2 media using the authenticated API only when displayed.
class StorageImage extends StatefulWidget {
  final String url;
  final double? width, height;
  final BoxFit? fit;
  final ImageLoadingBuilder? loadingBuilder;
  final ImageErrorWidgetBuilder? errorBuilder;

  const StorageImage(this.url, {super.key, this.width, this.height, this.fit,
    this.loadingBuilder, this.errorBuilder});

  @override
  State<StorageImage> createState() => _StorageImageState();
}

class _StorageImageState extends State<StorageImage> {
  late Future<String> _url;
  @override
  void initState() {
    super.initState();
    _url = StorageUrl.resolve(widget.url);
  }
  @override
  void didUpdateWidget(StorageImage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.url != widget.url) _url = StorageUrl.resolve(widget.url);
  }
  @override
  Widget build(BuildContext context) => FutureBuilder<String>(
    future: _url,
    builder: (context, snapshot) {
      if (snapshot.connectionState != ConnectionState.done) {
        return SizedBox(width: widget.width, height: widget.height,
            child: const Center(child: CircularProgressIndicator(strokeWidth: 2)));
      }
      if (snapshot.hasError || !snapshot.hasData) {
        return widget.errorBuilder?.call(context, snapshot.error ?? StateError('Media unavailable'), snapshot.stackTrace)
            ?? const Icon(Icons.broken_image);
      }
      return Image.network(snapshot.data!, width: widget.width, height: widget.height,
        fit: widget.fit, loadingBuilder: widget.loadingBuilder, errorBuilder: widget.errorBuilder);
    },
  );
}

class StorageAvatar extends StatelessWidget {
  final String? url;
  final double radius;
  final Color? backgroundColor;
  final ImageProvider? localImage;
  const StorageAvatar({super.key, this.url, required this.radius, this.backgroundColor, this.localImage});
  @override
  Widget build(BuildContext context) => CircleAvatar(
    radius: radius, backgroundColor: backgroundColor, backgroundImage: localImage,
    child: localImage != null ? null : (url == null || url!.isEmpty
        ? Icon(Icons.person, size: radius)
        : ClipOval(child: StorageImage(url!, width: radius*2, height: radius*2,
            fit: BoxFit.cover, errorBuilder: (context, error, stackTrace) => Icon(Icons.person, size: radius)))),
  );
}
