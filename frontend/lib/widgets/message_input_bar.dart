import 'package:flutter/material.dart';

import '../theme/app_color_scheme.dart';

/// Fixed bottom bar in [SellerConversationScreen]: a text field and a send
/// button. Reports the trimmed text via [onSend] and clears itself.
class MessageInputBar extends StatefulWidget {
  final ValueChanged<String> onSend;

  /// Bouton « Envoyer ma position » (épingle) : absent si null.
  final VoidCallback? onSendLocation;

  const MessageInputBar({super.key, required this.onSend, this.onSendLocation});

  @override
  State<MessageInputBar> createState() => _MessageInputBarState();
}

class _MessageInputBarState extends State<MessageInputBar> {
  final _controller = TextEditingController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _handleSend() {
    final text = _controller.text.trim();
    if (text.isEmpty) return;
    widget.onSend(text);
    _controller.clear();
  }

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;

    return SafeArea(
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 12, 10),
        decoration: BoxDecoration(
          color: colors.surface,
          border: Border(top: BorderSide(color: colors.border)),
        ),
        child: Row(
          children: [
            if (widget.onSendLocation != null)
              IconButton(
                tooltip: 'Envoyer ma position',
                icon: Icon(Icons.location_on_outlined, color: colors.primary),
                onPressed: widget.onSendLocation,
              ),
            Expanded(
              child: TextField(
                controller: _controller,
                minLines: 1,
                maxLines: 4,
                textInputAction: TextInputAction.send,
                onSubmitted: (_) => _handleSend(),
                decoration: InputDecoration(
                  hintText: 'Écrire un message...',
                  hintStyle: TextStyle(color: colors.textMuted, fontSize: 14),
                  filled: true,
                  fillColor: colors.inputFill,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(24), borderSide: BorderSide.none),
                ),
              ),
            ),
            const SizedBox(width: 8),
            CircleAvatar(
              radius: 22,
              backgroundColor: colors.primary,
              child: IconButton(
                icon: const Icon(Icons.send_rounded, color: Colors.white, size: 20),
                onPressed: _handleSend,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
