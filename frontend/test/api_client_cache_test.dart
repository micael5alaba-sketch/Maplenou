import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

import 'package:frontend/services/api_client.dart';

/// Régression : un GET mis en cache ne se terminait jamais (la requête attendait sa propre fin), ce qui bloquait
/// le panier, le profil, les commandes... en chargement infini.
void main() {
  test('un GET se termine, deux GET simultanés partagent une seule requête, et le cache sert le suivant', () async {
    var calls = 0;
    ApiClient.httpClientForTest = MockClient((request) async {
      calls++;
      await Future<void>.delayed(const Duration(milliseconds: 30));
      return http.Response('{"ok":true}', 200, headers: {'content-type': 'application/json'});
    });
    final client = ApiClient();

    final results = await Future.wait([client.get('/api/cart'), client.get('/api/cart')]).timeout(const Duration(seconds: 5));
    expect(results.first, {'ok': true});
    expect(calls, 1, reason: 'deux appels simultanés = une seule requête');

    final again = await client.get('/api/cart').timeout(const Duration(seconds: 5));
    expect(again, {'ok': true});
    expect(calls, 1, reason: 'servi par le cache de 8 s');
  });
}
