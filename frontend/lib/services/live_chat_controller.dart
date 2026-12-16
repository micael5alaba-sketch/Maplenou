import 'dart:async';

import 'package:flutter/widgets.dart';

import '../models/chat_message_model.dart';
import 'api_client.dart';
import 'conversation_service.dart';

/// Conversation « en direct », façon WhatsApp : le message qu'on envoie apparaît tout de suite (en attente de
/// confirmation), et ceux de l'autre personne arrivent seuls, sans actualiser la page (interrogation du serveur
/// toutes les 2,5 s tant que l'écran est ouvert et l'application au premier plan).
class LiveChatController extends ChangeNotifier with WidgetsBindingObserver {
  final String conversationId;
  final Future<List<ChatMessageModel>> Function() loader;
  final Future<void> Function(String content) sender;

  static const _interval = Duration(milliseconds: 2500);

  LiveChatController({
    required this.conversationId,
    required this.loader,
    required this.sender,
  });

  /// Messages dans l'ordre chronologique (ancien en haut, récent en bas), avec ceux en cours d'envoi.
  List<ChatMessageModel> messages = const [];
  bool loading = true;
  String? loadError;

  /// Dernière erreur d'envoi (affichée une fois par l'écran).
  String? sendError;

  List<ChatMessageModel> _server = const [];
  final List<_Pending> _pending = [];
  Timer? _timer;
  bool _refreshing = false;
  bool _disposed = false;
  int _localCounter = 0;
  final Set<String> _seenIncoming = {};
  bool _firstLoadDone = false;

  /// Vrai quand de nouveaux messages viennent d'arriver (l'écran fait défiler vers le bas).
  bool hasNewMessages = false;

  void start() {
    WidgetsBinding.instance.addObserver(this);
    refresh();
    _startTimer();
  }

  void _startTimer() {
    _timer?.cancel();
    _timer = Timer.periodic(_interval, (_) => refresh());
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      refresh();
      _startTimer();
    } else {
      _timer?.cancel();
    }
  }

  Future<void> refresh() async {
    if (_refreshing || _disposed) return;
    _refreshing = true;
    try {
      // Le serveur renvoie du plus récent au plus ancien : on inverse pour un affichage chronologique.
      final fresh = (await loader()).reversed.toList();
      if (_disposed) return;
      final incomingNew = fresh.where((m) => !m.isMine && !_seenIncoming.contains(m.id)).toList();
      _seenIncoming.addAll(incomingNew.map((m) => m.id));
      final changed = fresh.length != _server.length || (fresh.isNotEmpty && _server.isNotEmpty && fresh.last.id != _server.last.id);
      _server = fresh;
      // Les messages dont l'envoi est confirmé sont maintenant dans la liste du serveur.
      final hadConfirmed = _pending.any((p) => p.confirmed);
      _pending.removeWhere((p) => p.confirmed);
      loadError = null;
      // L'autre personne a écrit : on marque lu tout de suite, le point rouge disparaît.
      if (incomingNew.isNotEmpty || !_firstLoadDone) {
        unawaited(ConversationService().markAsRead(conversationId).catchError((_) {}));
      }
      if (changed) hasNewMessages = true;
      final wasLoading = loading;
      loading = false;
      _firstLoadDone = true;
      if (changed || hadConfirmed || wasLoading) {
        _rebuild();
      }
    } catch (e) {
      if (_disposed) return;
      // Hors ligne ou serveur lent : on garde ce qui est affiché, sans message d'erreur à chaque passage.
      if (loading) {
        loadError = e is ApiException ? e.message : 'Impossible de charger les messages.';
        loading = false;
        notifyListeners();
      }
    } finally {
      _refreshing = false;
    }
  }

  Future<void> send(String content) async {
    final text = content.trim();
    if (text.isEmpty) return;
    final pending = _Pending(ChatMessageModel(
      id: 'local-${_localCounter++}',
      content: text,
      sentAt: DateTime.now(),
      isMine: true,
    ));
    _pending.add(pending);
    hasNewMessages = true;
    _rebuild();
    try {
      await sender(text);
      pending.confirmed = true;
      await refresh();
      // Si le rafraîchissement n'a pas pu s'exécuter (déjà en cours), on le refait tout de suite.
      if (_pending.contains(pending)) {
        _refreshing = false;
        await refresh();
      }
    } catch (e) {
      _pending.remove(pending);
      sendError = e is ApiException ? e.message : "Message non envoyé, réessayez.";
      _rebuild();
    }
  }

  void _rebuild() {
    messages = [..._server, ..._pending.map((p) => p.message)];
    notifyListeners();
  }

  @override
  void dispose() {
    _disposed = true;
    _timer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }
}

class _Pending {
  final ChatMessageModel message;
  bool confirmed = false;
  _Pending(this.message);
}
