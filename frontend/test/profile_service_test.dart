import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

import 'package:frontend/services/api_client.dart';
import 'package:frontend/services/profile_service.dart';

/// Le profil charge compte, commandes en cours et adresses en parallèle : il doit s'afficher même si les deux
/// derniers échouent, et ne jamais lever d'erreur de type.
void main() {
  http.Response json(String body) => http.Response(body, 200, headers: {'content-type': 'application/json'});

  test('profil complet', () async {
    ApiClient.httpClientForTest = MockClient((request) async {
      final path = request.url.path;
      if (path == '/api/users/me') {
        return json('{"id":"u1","fullName":"Ama Konan","phoneNumber":"+22890000000","phoneVerified":true}');
      }
      if (path == '/api/orders/summary') return json('{"ongoing":2}');
      if (path == '/api/users/me/addresses') {
        return json('[{"id":"a1","label":"Maison","city":"Lomé","district":"Tokoin","isDefault":true}]');
      }
      return http.Response('{}', 404);
    });
    final profile = await ProfileService().getCurrentProfile().timeout(const Duration(seconds: 10));
    expect(profile.fullName, 'Ama Konan');
    expect(profile.ongoingOrdersCount, 2);
  });

  test('profil affiché même si commandes et adresses échouent', () async {
    ApiClient().clearCache();
    ApiClient.httpClientForTest = MockClient((request) async {
      if (request.url.path == '/api/users/me') {
        return json('{"id":"u1","fullName":"Ama Konan","phoneNumber":"+22890000000","phoneVerified":true}');
      }
      return http.Response('{"message":"boom"}', 500);
    });
    final profile = await ProfileService().getCurrentProfile().timeout(const Duration(seconds: 10));
    expect(profile.fullName, 'Ama Konan');
    expect(profile.ongoingOrdersCount, 0);
  });
}
