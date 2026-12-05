import 'package:flutter/material.dart';

import '../services/api_client.dart';
import '../services/legal_service.dart';
import '../theme/app_color_scheme.dart';

/// Documents légaux consultables à tout moment : CGU/CGV, contrats, politiques, mentions légales
/// (`GET /api/legal/documents`). Accessible depuis le profil, le centre d'aide et l'inscription.
class LegalDocumentsScreen extends StatefulWidget {
  const LegalDocumentsScreen({super.key});

  @override
  State<LegalDocumentsScreen> createState() => _LegalDocumentsScreenState();
}

class _LegalDocumentsScreenState extends State<LegalDocumentsScreen> {
  late Future<List<LegalDocumentSummary>> _future = LegalService().list();

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    return Scaffold(
      backgroundColor: colors.lightBackground,
      appBar: AppBar(
        backgroundColor: colors.lightBackground,
        elevation: 0,
        foregroundColor: colors.textDark,
        title: const Text('Documents légaux', style: TextStyle(fontWeight: FontWeight.bold)),
      ),
      body: FutureBuilder<List<LegalDocumentSummary>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) {
            return Center(
              child: Padding(
                padding: const EdgeInsets.all(24),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  Text(snap.error is ApiException ? (snap.error as ApiException).message : 'Chargement impossible.',
                      textAlign: TextAlign.center, style: TextStyle(color: colors.textMuted)),
                  const SizedBox(height: 12),
                  OutlinedButton(onPressed: () => setState(() => _future = LegalService().list()), child: const Text('Réessayer')),
                ]),
              ),
            );
          }
          final docs = snap.data!;
          return ListView.separated(
            padding: const EdgeInsets.all(16),
            itemCount: docs.length,
            separatorBuilder: (_, _) => const SizedBox(height: 8),
            itemBuilder: (context, i) {
              final d = docs[i];
              return ListTile(
                tileColor: colors.surface,
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                leading: Icon(Icons.description_outlined, color: colors.primary),
                title: Text(d.title, style: TextStyle(fontWeight: FontWeight.w600, color: colors.textDark)),
                subtitle: Text('Version ${d.version}'),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => LegalDocumentScreen(type: d.type, title: d.title))),
              );
            },
          );
        },
      ),
    );
  }
}

/// Lecture d'un document (texte Markdown simple : titres, listes, tableaux).
class LegalDocumentScreen extends StatefulWidget {
  final String type;
  final String title;

  const LegalDocumentScreen({super.key, required this.type, required this.title});

  @override
  State<LegalDocumentScreen> createState() => _LegalDocumentScreenState();
}

class _LegalDocumentScreenState extends State<LegalDocumentScreen> {
  late Future<LegalDocument> _future = LegalService().get(widget.type);

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    return Scaffold(
      backgroundColor: colors.lightBackground,
      appBar: AppBar(
        backgroundColor: colors.lightBackground,
        elevation: 0,
        foregroundColor: colors.textDark,
        title: Text(widget.title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
      ),
      body: FutureBuilder<LegalDocument>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) {
            return Center(
              child: OutlinedButton(
                onPressed: () => setState(() => _future = LegalService().get(widget.type)),
                child: const Text('Chargement impossible. Réessayer'),
              ),
            );
          }
          final doc = snap.data!;
          return SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 32),
            child: SelectionArea(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Version ${doc.version}', style: TextStyle(fontSize: 12, color: colors.textMuted)),
                  const SizedBox(height: 8),
                  ..._render(doc.content, colors),
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  /// Rendu minimal du Markdown des documents : `#`, `##`, `###`, `- ` et lignes de tableau `| a | b |`.
  List<Widget> _render(String md, dynamic colors) {
    final widgets = <Widget>[];
    for (final raw in md.split('\n')) {
      final line = raw.trimRight();
      if (line.isEmpty) {
        widgets.add(const SizedBox(height: 6));
      } else if (line.startsWith('### ')) {
        widgets.add(_heading(line.substring(4), 15, colors));
      } else if (line.startsWith('## ')) {
        widgets.add(_heading(line.substring(3), 17, colors));
      } else if (line.startsWith('# ')) {
        widgets.add(_heading(line.substring(2), 20, colors));
      } else if (line.startsWith('- ')) {
        widgets.add(Padding(
          padding: const EdgeInsets.only(left: 8, top: 3, bottom: 3),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('•  ', style: TextStyle(color: colors.textDark)),
            Expanded(child: Text(line.substring(2), style: TextStyle(color: colors.textDark, height: 1.45))),
          ]),
        ));
      } else if (line.startsWith('|')) {
        final cells = line.split('|').map((c) => c.trim()).where((c) => c.isNotEmpty).toList();
        widgets.add(Container(
          margin: const EdgeInsets.symmetric(vertical: 2),
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(color: colors.surface, borderRadius: BorderRadius.circular(10)),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            for (final c in cells) Expanded(child: Padding(padding: const EdgeInsets.only(right: 6), child: Text(c, style: TextStyle(fontSize: 13, color: colors.textDark)))),
          ]),
        ));
      } else {
        widgets.add(Padding(
          padding: const EdgeInsets.symmetric(vertical: 3),
          child: Text(line, style: TextStyle(color: colors.textDark, height: 1.5)),
        ));
      }
    }
    return widgets;
  }

  Widget _heading(String text, double size, dynamic colors) => Padding(
        padding: const EdgeInsets.only(top: 14, bottom: 4),
        child: Text(text, style: TextStyle(fontSize: size, fontWeight: FontWeight.bold, color: colors.textDark)),
      );
}
