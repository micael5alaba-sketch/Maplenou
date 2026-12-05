import 'package:flutter/material.dart';

import '../services/api_client.dart';
import '../services/claim_service.dart';
import '../services/media_upload_service.dart';
import '../theme/app_color_scheme.dart';

/// Réclamation sur une commande livrée : à faire dans les 3 jours après la livraison, avec une
/// description et au moins une photo (politique de retour, articles 4 et 5).
class ClaimScreen extends StatefulWidget {
  final String subOrderId;

  const ClaimScreen({super.key, required this.subOrderId});

  @override
  State<ClaimScreen> createState() => _ClaimScreenState();
}

class _ClaimScreenState extends State<ClaimScreen> {
  static const _types = {
    'DAMAGED': 'Produit endommagé',
    'WRONG_ITEM': 'Produit erroné (différent de la commande)',
    'INCOMPLETE': 'Produit incomplet',
    'NOT_AS_DESCRIBED': 'Non conforme à la description',
    'DEFECTIVE': 'Produit défectueux',
  };

  final _reason = TextEditingController();
  final _photos = <String>[];
  String _type = 'DAMAGED';
  bool _uploading = false;
  bool _sending = false;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  void _message(String text) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _addPhoto() async {
    setState(() => _uploading = true);
    try {
      final url = await MediaUploadService().pickImageAndUpload(folder: 'claims');
      if (url != null) setState(() => _photos.add(url));
    } on ApiException catch (e) {
      _message(e.message);
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  Future<void> _submit() async {
    final reason = _reason.text.trim();
    if (reason.length < 10) {
      _message('Décrivez le problème en quelques mots (10 caractères minimum).');
      return;
    }
    if (_photos.isEmpty) {
      _message('Ajoutez au moins une photo du problème.');
      return;
    }
    setState(() => _sending = true);
    try {
      await ClaimService().submit(subOrderId: widget.subOrderId, claimType: _type, reason: reason, photoUrls: _photos);
      if (!mounted) return;
      Navigator.of(context).pop(true);
      _message('Réclamation envoyée. Maplenou l\'examine et vous répond rapidement.');
    } on ApiException catch (e) {
      _message(e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    return Scaffold(
      backgroundColor: colors.surface,
      appBar: AppBar(title: const Text('Faire une réclamation'), backgroundColor: colors.surface, elevation: 0),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text('Vous avez 3 jours après la livraison pour signaler un problème.', style: TextStyle(color: colors.textMuted)),
          const SizedBox(height: 16),
          for (final entry in _types.entries)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(_type == entry.key ? Icons.radio_button_checked : Icons.radio_button_unchecked,
                  color: _type == entry.key ? colors.primary : colors.textMuted),
              title: Text(entry.value),
              onTap: () => setState(() => _type = entry.key),
            ),
          const SizedBox(height: 8),
          TextField(
            controller: _reason,
            maxLines: 4,
            maxLength: 1000,
            decoration: const InputDecoration(hintText: 'Décrivez le problème', border: OutlineInputBorder()),
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              for (final url in _photos)
                Stack(children: [
                  Image.network(url, width: 80, height: 80, fit: BoxFit.cover),
                  Positioned(
                    right: 0,
                    top: 0,
                    child: GestureDetector(
                      onTap: () => setState(() => _photos.remove(url)),
                      child: const CircleAvatar(radius: 10, backgroundColor: Colors.black54, child: Icon(Icons.close, size: 14, color: Colors.white)),
                    ),
                  ),
                ]),
              if (_photos.length < 6)
                OutlinedButton.icon(
                  onPressed: _uploading ? null : _addPhoto,
                  icon: const Icon(Icons.add_a_photo_outlined),
                  label: Text(_uploading ? 'Envoi...' : 'Ajouter une photo'),
                ),
            ],
          ),
          const SizedBox(height: 24),
          SizedBox(
            height: 50,
            child: ElevatedButton(
              onPressed: _sending ? null : _submit,
              style: ElevatedButton.styleFrom(backgroundColor: colors.primary, foregroundColor: Colors.white),
              child: Text(_sending ? 'Envoi...' : 'Envoyer la réclamation'),
            ),
          ),
        ],
      ),
    );
  }
}
