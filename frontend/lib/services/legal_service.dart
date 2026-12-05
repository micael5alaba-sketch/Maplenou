import 'api_client.dart';

/// Un document légal (CGU/CGV, contrat vendeur, politique de livraison...). Miroir de
/// `legal/dto/LegalDtos.java`.
class LegalDocumentSummary {
  final String type;
  final String title;
  final String version;
  final bool requiresAcceptance;

  const LegalDocumentSummary({required this.type, required this.title, required this.version, required this.requiresAcceptance});

  factory LegalDocumentSummary.fromJson(Map<String, dynamic> j) => LegalDocumentSummary(
        type: j['type'] as String,
        title: j['title'] as String,
        version: j['version'] as String,
        requiresAcceptance: j['requiresAcceptance'] as bool? ?? false,
      );
}

class LegalDocument {
  final String type;
  final String title;
  final String version;
  final String content;

  const LegalDocument({required this.type, required this.title, required this.version, required this.content});

  factory LegalDocument.fromJson(Map<String, dynamic> j) => LegalDocument(
        type: j['type'] as String,
        title: j['title'] as String,
        version: j['version'] as String,
        content: j['content'] as String,
      );
}

/// `legal/LegalController.java` : documents consultables à tout moment (sans compte) et journal d'acceptation.
class LegalService {
  final _client = ApiClient();

  Future<List<LegalDocumentSummary>> list() async {
    final data = await _client.get('/api/legal/documents') as List<dynamic>;
    return data.map((e) => LegalDocumentSummary.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<LegalDocument> get(String type) async {
    final data = await _client.get('/api/legal/documents/$type') as Map<String, dynamic>;
    return LegalDocument.fromJson(data);
  }
}
