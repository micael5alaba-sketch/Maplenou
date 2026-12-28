import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import '../models/chat_message_model.dart';
import '../theme/app_color_scheme.dart';

/// One message bubble in [SellerConversationScreen] — green and
/// right-aligned for the seller's own messages, white and left-aligned
/// for the other participant's.
class ChatBubble extends StatelessWidget {
  final ChatMessageModel message;

  const ChatBubble({super.key, required this.message});

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    final isMine = message.isMine;

    return Align(
      alignment: isMine ? Alignment.centerRight : Alignment.centerLeft,
      child: Container(
        constraints: BoxConstraints(maxWidth: MediaQuery.of(context).size.width * 0.72),
        margin: const EdgeInsets.symmetric(vertical: 4),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: BoxDecoration(
          color: isMine ? colors.primary : colors.surface,
          borderRadius: BorderRadius.only(
            topLeft: const Radius.circular(16),
            topRight: const Radius.circular(16),
            bottomLeft: Radius.circular(isMine ? 16 : 4),
            bottomRight: Radius.circular(isMine ? 4 : 16),
          ),
          boxShadow: [
            BoxShadow(color: Colors.black.withValues(alpha: 0.05), blurRadius: 8, offset: const Offset(0, 3)),
          ],
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            _buildContent(isMine ? Colors.white : colors.textDark),
            const SizedBox(height: 4),
            Text(
              _formatTime(message.sentAt),
              style: TextStyle(
                fontSize: 10,
                color: isMine ? Colors.white.withValues(alpha: 0.75) : colors.textMuted,
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// Texte du message avec ses liens (https://...) cliquables : produit partagé, position envoyée sur la carte...
  Widget _buildContent(Color color) {
    final style = TextStyle(color: color, height: 1.3);
    final matches = _linkPattern.allMatches(message.content).toList();
    if (matches.isEmpty) return Text(message.content, style: style);
    final spans = <InlineSpan>[];
    var cursor = 0;
    for (final m in matches) {
      if (m.start > cursor) spans.add(TextSpan(text: message.content.substring(cursor, m.start)));
      final url = m.group(0)!;
      spans.add(TextSpan(
        text: url,
        style: const TextStyle(decoration: TextDecoration.underline, fontWeight: FontWeight.w600),
        recognizer: TapGestureRecognizer()
          ..onTap = () => launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication),
      ));
      cursor = m.end;
    }
    if (cursor < message.content.length) spans.add(TextSpan(text: message.content.substring(cursor)));
    return Text.rich(TextSpan(style: style, children: spans));
  }

  static final _linkPattern = RegExp(r'https?://[^\s]+');

  String _formatTime(DateTime dateTime) {
    final hour = dateTime.hour.toString().padLeft(2, '0');
    final minute = dateTime.minute.toString().padLeft(2, '0');
    return '$hour:$minute';
  }
}
