import 'package:flutter_test/flutter_test.dart';
import 'package:frontend/models/chat_message_model.dart';
import 'package:frontend/services/live_chat_controller.dart';

ChatMessageModel msg(String id, String text, {required bool mine, int minute = 0}) => ChatMessageModel(
      id: id,
      content: text,
      sentAt: DateTime(2026, 12, 17, 10, minute),
      isMine: mine,
    );

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('le message envoye apparait tout de suite puis est remplace par celui du serveur, sans doublon', () async {
    // Le serveur renvoie du plus récent au plus ancien.
    var server = <ChatMessageModel>[msg('1', 'Bonjour', mine: false)];
    final sent = <String>[];
    final chat = LiveChatController(
      conversationId: 'c1',
      loader: () async => List.of(server),
      sender: (text) async {
        sent.add(text);
        server = [msg('2', text, mine: true, minute: 1), ...server];
      },
    );

    await chat.refresh();
    expect(chat.loading, isFalse);
    expect(chat.messages.map((m) => m.content), ['Bonjour']);

    final future = chat.send('Salut');
    // Avant même la réponse du serveur : le message est déjà affiché.
    expect(chat.messages.map((m) => m.content), ['Bonjour', 'Salut']);
    await future;

    expect(sent, ['Salut']);
    expect(chat.messages.map((m) => m.content), ['Bonjour', 'Salut']);
    expect(chat.messages.last.id, '2', reason: 'remplace par la version confirmee du serveur');
    chat.dispose();
  });

  test('un message de l autre personne arrive sans action et declenche le defilement', () async {
    var server = <ChatMessageModel>[msg('1', 'Bonjour', mine: false)];
    final chat = LiveChatController(
      conversationId: 'c1',
      loader: () async => List.of(server),
      sender: (_) async {},
    );
    await chat.refresh();
    chat.hasNewMessages = false;

    server = [msg('2', 'Tu es ou ?', mine: false, minute: 2), ...server];
    await chat.refresh();

    expect(chat.messages.map((m) => m.content), ['Bonjour', 'Tu es ou ?']);
    expect(chat.hasNewMessages, isTrue);
    chat.dispose();
  });

  test('un envoi qui echoue retire le message et signale l erreur', () async {
    final chat = LiveChatController(
      conversationId: 'c1',
      loader: () async => <ChatMessageModel>[],
      sender: (_) async => throw Exception('hors ligne'),
    );
    await chat.refresh();
    await chat.send('Test');
    expect(chat.messages, isEmpty);
    expect(chat.sendError, isNotNull);
    chat.dispose();
  });
}
