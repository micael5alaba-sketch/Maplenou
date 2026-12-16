import 'package:flutter/material.dart';

import '../services/live_chat_controller.dart';
import '../services/seller_messaging_service.dart';
import '../theme/app_color_scheme.dart';
import '../widgets/chat_bubble.dart';
import '../widgets/message_input_bar.dart';
import '../widgets/skeleton.dart';

/// One conversation thread — reached from [SellerMessagesScreen],
/// [BuyerMessagesScreen], or directly from a tapped push notification (voir
/// [PushNotificationService] — dans ce cas [participantName] est inconnu
/// tant que les messages n'ont pas chargé, l'en-tête affiche un nom générique).
///
/// Backed by [SellerMessagingService] (`GET/POST /api/conversations/{id}/messages`).
class SellerConversationScreen extends StatefulWidget {
  final String conversationId;
  final String? participantName;
  final String? participantAvatarUrl;

  const SellerConversationScreen({
    super.key,
    required this.conversationId,
    this.participantName,
    this.participantAvatarUrl,
  });

  @override
  State<SellerConversationScreen> createState() => _SellerConversationScreenState();
}

class _SellerConversationScreenState extends State<SellerConversationScreen> {
  final _service = SellerMessagingService();
  final _scrollController = ScrollController();
  late final LiveChatController _chat;

  static const _quickReplies = [
    "J'arrive dans 5 min",
    'Merci pour votre commande !',
    'Le colis est prêt',
  ];

  @override
  void initState() {
    super.initState();
    _chat = LiveChatController(
      conversationId: widget.conversationId,
      loader: () => _service.getMessages(widget.conversationId),
      sender: (content) => _service.sendMessage(widget.conversationId, content),
    )..addListener(_onChatChanged);
    _chat.start();
  }

  /// Nouveau message (envoyé ou reçu) : on descend en bas, comme dans WhatsApp, sauf si on lit plus haut.
  void _onChatChanged() {
    if (!mounted) return;
    final error = _chat.sendError;
    if (error != null) {
      _chat.sendError = null;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(error)));
    }
    final nearBottom = !_scrollController.hasClients ||
        _scrollController.position.maxScrollExtent - _scrollController.offset < 160;
    if (_chat.hasNewMessages) {
      _chat.hasNewMessages = false;
      if (nearBottom) _scrollToBottom();
    }
    setState(() {});
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) {
        _scrollController.jumpTo(_scrollController.position.maxScrollExtent);
      }
    });
  }

  @override
  void dispose() {
    _chat.removeListener(_onChatChanged);
    _chat.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  Future<void> _handleSend(String content) => _chat.send(content);

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;

    return Scaffold(
      backgroundColor: colors.homeBackground,
      body: SafeArea(
        child: Column(
          children: [
            _buildHeader(colors),
            Expanded(
              child: _chat.loading
                  ? const LoadingView()
                  : _chat.loadError != null && _chat.messages.isEmpty
                      ? Center(child: Text(_chat.loadError!, style: TextStyle(color: colors.textMuted)))
                      : ListView(
                          controller: _scrollController,
                          padding: const EdgeInsets.all(16),
                          children: [for (final message in _chat.messages) ChatBubble(message: message)],
                        ),
            ),
            _buildQuickReplies(colors),
            MessageInputBar(onSend: _handleSend),
          ],
        ),
      ),
    );
  }

  Widget _buildHeader(AppColorScheme colors) {
    return Container(
      color: colors.surface,
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
      child: Row(
        children: [
          IconButton(
            icon: Icon(Icons.arrow_back_rounded, color: colors.textDark),
            onPressed: () => Navigator.of(context).pop(),
          ),
          CircleAvatar(
            radius: 18,
            backgroundColor: colors.inputFill,
            backgroundImage: widget.participantAvatarUrl != null ? NetworkImage(widget.participantAvatarUrl!) : null,
            child: widget.participantAvatarUrl == null
                ? Text(
                    (widget.participantName?.isNotEmpty ?? false) ? widget.participantName![0].toUpperCase() : '?',
                    style: TextStyle(fontWeight: FontWeight.bold, color: colors.primary, fontSize: 13),
                  )
                : null,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              widget.participantName ?? 'Conversation',
              style: TextStyle(fontWeight: FontWeight.bold, color: colors.textDark),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildQuickReplies(AppColorScheme colors) {
    return SizedBox(
      height: 42,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 16),
        itemCount: _quickReplies.length,
        separatorBuilder: (_, _) => const SizedBox(width: 8),
        itemBuilder: (context, index) {
          final reply = _quickReplies[index];
          return OutlinedButton(
            onPressed: () => _handleSend(reply),
            style: OutlinedButton.styleFrom(
              foregroundColor: colors.textDark,
              side: BorderSide(color: colors.border),
              padding: const EdgeInsets.symmetric(horizontal: 14),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
            ),
            child: Text(reply, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
          );
        },
      ),
    );
  }
}
