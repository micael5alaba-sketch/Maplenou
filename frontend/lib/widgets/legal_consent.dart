import 'package:flutter/material.dart';

import '../screens/legal_documents_screen.dart';
import '../theme/app_color_scheme.dart';

/// Case « J'ai lu et j'accepte » avec liens vers les documents concernés (acceptation électronique,
/// journalisée côté serveur avec la date, l'heure, le compte et la version).
class LegalConsent extends StatelessWidget {
  final bool value;
  final ValueChanged<bool> onChanged;
  final String prefix;

  /// Documents cités : (texte du lien, type de document côté serveur).
  final List<(String, String)> documents;

  const LegalConsent({super.key, required this.value, required this.onChanged, required this.prefix, required this.documents});

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Checkbox(value: value, onChanged: (v) => onChanged(v ?? false), activeColor: colors.primary),
        Expanded(
          child: Padding(
            padding: const EdgeInsets.only(top: 12),
            child: Wrap(
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text('$prefix ', style: TextStyle(fontSize: 13, color: colors.textDark, height: 1.4)),
                for (var i = 0; i < documents.length; i++) ...[
                  GestureDetector(
                    onTap: () => Navigator.of(context).push(MaterialPageRoute(
                      builder: (_) => LegalDocumentScreen(type: documents[i].$2, title: documents[i].$1),
                    )),
                    child: Text(documents[i].$1,
                        style: TextStyle(fontSize: 13, color: colors.primary, decoration: TextDecoration.underline, height: 1.4)),
                  ),
                  if (i < documents.length - 1) Text(' et ', style: TextStyle(fontSize: 13, color: colors.textDark)),
                ],
              ],
            ),
          ),
        ),
      ],
    );
  }
}
