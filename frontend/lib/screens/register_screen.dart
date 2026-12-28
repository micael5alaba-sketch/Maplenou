import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../l10n/app_localizations.dart';
import '../services/api_client.dart';
import '../services/app_router.dart';
import '../services/auth_service.dart';
import '../theme/app_color_scheme.dart';
import '../widgets/app_logo.dart';
import '../widgets/legal_consent.dart';
import '../widgets/primary_button.dart';
import 'seller_registration_screen.dart';

/// Indicatif + longueur exacte attendue pour les deux marchés cibles
/// (cahier des charges §1 : Togo, Bénin) — un numéro à 9 chiffres sans
/// indicatif passait auparavant sans aucun contrôle (signalé dans le
/// rapport de test du 21/10/2026). Togo : +228, 8 chiffres. Bénin : +229,
/// 10 chiffres (nouveau plan de numérotation depuis le 30/11/2024, préfixe
/// "01" obligatoire inclus dans ces 10 chiffres).
class _PhoneCountry {
  final String flag;
  final String dialCode;
  final String name;
  final int digitCount;

  const _PhoneCountry({required this.flag, required this.dialCode, required this.name, required this.digitCount});
}

const List<_PhoneCountry> _phoneCountries = [
  _PhoneCountry(flag: '🇹🇬', dialCode: '+228', name: 'Togo', digitCount: 8),
  _PhoneCountry(flag: '🇧🇯', dialCode: '+229', name: 'Bénin', digitCount: 10),
];

/// Inscription (`POST /api/auth/register`, `auth/AuthController.java`).
/// Le compte est Acheteur par défaut, sauf si [intendedRole] vaut 'courier' :
/// dans ce cas le compte est créé directement avec le rôle `DELIVERY_AGENT`
/// (`accountType` envoyé au backend, cahier des charges §3.3 — livreur
/// indépendant). 'seller' enchaîne directement sur la candidature vendeur
/// ([SellerRegistrationScreen]) plutôt que d'obliger à la retrouver plus
/// tard dans les paramètres du profil.
class RegisterScreen extends StatefulWidget {
  final String intendedRole;

  const RegisterScreen({super.key, this.intendedRole = 'buyer'});

  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  final _formKey = GlobalKey<FormState>();
  final _fullNameController = TextEditingController();
  final _phoneController = TextEditingController();
  final _emailController = TextEditingController();
  final _passwordController = TextEditingController();
  final _confirmPasswordController = TextEditingController();
  final _authService = AuthService();

  _PhoneCountry _selectedCountry = _phoneCountries.first;
  bool _isSubmitting = false;
  bool _obscurePassword = true;
  bool _obscureConfirmPassword = true;
  DateTime? _birthDate;
  bool _termsAccepted = false;
  String? _consentError;
  String? _errorMessage;

  @override
  void dispose() {
    _fullNameController.dispose();
    _phoneController.dispose();
    _emailController.dispose();
    _passwordController.dispose();
    _confirmPasswordController.dispose();
    super.dispose();
  }

  Future<void> _handleSubmit() async {
    final formOk = _formKey.currentState!.validate();
    // Âge minimum 18 ans et acceptation obligatoire (mise à jour du 1er décembre 2026)
    String? consentError;
    if (_birthDate == null) {
      consentError = 'Indiquez votre date de naissance.';
    } else if (!_isAdult(_birthDate!)) {
      consentError = 'Maplenou est réservé aux personnes de 18 ans révolus.';
    } else if (!_termsAccepted) {
      consentError = 'Vous devez accepter les conditions pour créer un compte.';
    }
    setState(() => _consentError = consentError);
    if (!formOk || consentError != null) return;

    setState(() {
      _isSubmitting = true;
      _errorMessage = null;
    });

    try {
      final user = await _authService.register(
        fullName: _fullNameController.text.trim(),
        phoneNumber: _selectedCountry.dialCode + _phoneController.text.trim(),
        email: _emailController.text.trim(),
        password: _passwordController.text,
        accountType: widget.intendedRole == 'courier' ? 'DELIVERY_AGENT' : null,
        birthDate: _birthDate!,
        termsAccepted: _termsAccepted,
      );
      if (!mounted) return;

      final Widget next;
      if (widget.intendedRole == 'seller') {
        next = const SellerRegistrationScreen(standalone: true);
      } else {
        next = await AppRouter.resolveHomeScreen(user);
      }
      if (!mounted) return;
      Navigator.of(context).pushAndRemoveUntil(
        MaterialPageRoute(builder: (_) => next),
        (route) => false,
      );
    } on ApiException catch (e) {
      setState(() => _errorMessage = e.message);
    } finally {
      if (mounted) setState(() => _isSubmitting = false);
    }
  }

  bool _isAdult(DateTime birth) {
    final now = DateTime.now();
    final eighteen = DateTime(birth.year + 18, birth.month, birth.day);
    return !eighteen.isAfter(DateTime(now.year, now.month, now.day));
  }

  Future<void> _pickBirthDate() async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: _birthDate ?? DateTime(now.year - 25, now.month, now.day),
      firstDate: DateTime(1920),
      lastDate: now,
      helpText: 'Date de naissance',
    );
    if (picked != null) setState(() => _birthDate = picked);
  }

  String get _birthDateLabel {
    final d = _birthDate;
    if (d == null) return 'Date de naissance (18 ans minimum)';
    return '${d.day.toString().padLeft(2, '0')}/${d.month.toString().padLeft(2, '0')}/${d.year}';
  }

  @override
  Widget build(BuildContext context) {
    final colors = context.colors;
    final l10n = AppLocalizations.of(context)!;

    return Scaffold(
      backgroundColor: colors.lightBackground,
      appBar: AppBar(backgroundColor: colors.lightBackground, elevation: 0, foregroundColor: colors.textDark),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.symmetric(horizontal: 28, vertical: 12),
            child: Form(
              key: _formKey,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Center(child: AppLogo(variant: AppLogoVariant.stackedColor, size: 110)),
                  const SizedBox(height: 24),
                  Text(
                    l10n.registerTitle,
                    textAlign: TextAlign.center,
                    style: TextStyle(fontSize: 24, fontWeight: FontWeight.bold, color: colors.textDark),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    l10n.registerSubtitle,
                    textAlign: TextAlign.center,
                    style: TextStyle(fontSize: 13, color: colors.textMuted, height: 1.4),
                  ),
                  const SizedBox(height: 28),
                  if (_errorMessage != null) ...[
                    Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: colors.error.withValues(alpha: 0.08),
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: colors.error.withValues(alpha: 0.3)),
                      ),
                      child: Text(_errorMessage!, style: TextStyle(color: colors.error, fontSize: 13)),
                    ),
                    const SizedBox(height: 16),
                  ],
                  TextFormField(
                    controller: _fullNameController,
                    textCapitalization: TextCapitalization.words,
                    decoration: _inputDecoration(context, l10n.fullNameHint, Icons.person_outline_rounded),
                    validator: (value) =>
                        (value == null || value.trim().length < 2) ? l10n.fullNameRequired : null,
                  ),
                  const SizedBox(height: 16),
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Container(
                        height: 52,
                        padding: const EdgeInsets.symmetric(horizontal: 10),
                        decoration: BoxDecoration(
                          color: colors.inputFill,
                          borderRadius: BorderRadius.circular(14),
                          border: Border.all(color: colors.border),
                        ),
                        child: DropdownButtonHideUnderline(
                          child: DropdownButton<_PhoneCountry>(
                            value: _selectedCountry,
                            items: _phoneCountries
                                .map((c) => DropdownMenuItem(
                                      value: c,
                                      child: Text('${c.flag} ${c.dialCode}', style: TextStyle(color: colors.textDark)),
                                    ))
                                .toList(),
                            onChanged: (country) {
                              if (country == null) return;
                              setState(() => _selectedCountry = country);
                              _formKey.currentState?.validate();
                            },
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: TextFormField(
                          controller: _phoneController,
                          keyboardType: TextInputType.phone,
                          inputFormatters: [
                            FilteringTextInputFormatter.digitsOnly,
                            LengthLimitingTextInputFormatter(_selectedCountry.digitCount),
                          ],
                          decoration: _inputDecoration(context, l10n.phoneNumberHint, Icons.phone_outlined),
                          validator: (value) {
                            final digits = (value ?? '').replaceAll(RegExp(r'[^0-9]'), '');
                            if (digits.length != _selectedCountry.digitCount) {
                              return l10n.phoneNumberDigitsRequired(_selectedCountry.name, _selectedCountry.digitCount);
                            }
                            return null;
                          },
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _emailController,
                    keyboardType: TextInputType.emailAddress,
                    autofillHints: const [AutofillHints.email],
                    decoration: _inputDecoration(context, 'Adresse email (pour récupérer votre mot de passe)', Icons.mail_outline_rounded),
                    validator: (value) {
                      final v = value?.trim() ?? '';
                      if (!RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]{2,}$').hasMatch(v)) {
                        return 'Saisissez une adresse email valide';
                      }
                      return null;
                    },
                  ),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _passwordController,
                    obscureText: _obscurePassword,
                    decoration: _inputDecoration(context, l10n.passwordHint, Icons.lock_outline_rounded).copyWith(
                      suffixIcon: IconButton(
                        icon: Icon(
                          _obscurePassword ? Icons.visibility_outlined : Icons.visibility_off_outlined,
                          color: colors.textMuted,
                        ),
                        onPressed: () => setState(() => _obscurePassword = !_obscurePassword),
                      ),
                    ),
                    validator: (value) {
                      if (value == null || value.length < 8) {
                        return l10n.passwordRule;
                      }
                      if (!RegExp(r'^(?=.*[A-Z])(?=.*[0-9]).{8,}$').hasMatch(value)) {
                        return l10n.passwordRule;
                      }
                      return null;
                    },
                  ),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _confirmPasswordController,
                    obscureText: _obscureConfirmPassword,
                    decoration: _inputDecoration(context, l10n.confirmPasswordHint, Icons.lock_outline_rounded).copyWith(
                      suffixIcon: IconButton(
                        icon: Icon(
                          _obscureConfirmPassword ? Icons.visibility_outlined : Icons.visibility_off_outlined,
                          color: colors.textMuted,
                        ),
                        onPressed: () => setState(() => _obscureConfirmPassword = !_obscureConfirmPassword),
                      ),
                    ),
                    validator: (value) {
                      if (value != _passwordController.text) {
                        return l10n.confirmPasswordMismatch;
                      }
                      return null;
                    },
                  ),
                  const SizedBox(height: 16),
                  InkWell(
                    onTap: _pickBirthDate,
                    borderRadius: BorderRadius.circular(14),
                    child: InputDecorator(
                      decoration: _inputDecoration(context, '', Icons.cake_outlined),
                      child: Text(_birthDateLabel,
                          style: TextStyle(fontSize: 14, color: _birthDate == null ? colors.textMuted : colors.textDark)),
                    ),
                  ),
                  const SizedBox(height: 12),
                  LegalConsent(
                    value: _termsAccepted,
                    onChanged: (v) => setState(() => _termsAccepted = v),
                    prefix: "J'ai lu et j'accepte les",
                    documents: [
                      ("Conditions d'utilisation et de vente", 'BUYER_TERMS'),
                      ('Politique de confidentialité', 'PRIVACY_POLICY'),
                      if (widget.intendedRole == 'courier') ('Contrat Agent de Livraison', 'DELIVERY_AGENT_CONTRACT'),
                    ],
                  ),
                  if (_consentError != null)
                    Padding(
                      padding: const EdgeInsets.only(left: 12, top: 2),
                      child: Text(_consentError!, style: TextStyle(color: colors.error, fontSize: 12)),
                    ),
                  const SizedBox(height: 20),
                  PrimaryButton(
                    label: l10n.registerButton,
                    isLoading: _isSubmitting,
                    onPressed: _handleSubmit,
                  ),
                  const SizedBox(height: 12),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  InputDecoration _inputDecoration(BuildContext context, String hint, IconData icon) {
    final colors = context.colors;
    final border = OutlineInputBorder(
      borderRadius: BorderRadius.circular(14),
      borderSide: BorderSide(color: colors.border),
    );

    return InputDecoration(
      hintText: hint,
      prefixIcon: Icon(icon, color: colors.textMuted),
      hintStyle: TextStyle(color: colors.textMuted, fontSize: 14),
      filled: true,
      fillColor: colors.inputFill,
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
      border: border,
      enabledBorder: border,
      focusedBorder: border.copyWith(borderSide: BorderSide(color: colors.primary, width: 1.6)),
      errorBorder: border.copyWith(borderSide: BorderSide(color: colors.error)),
      focusedErrorBorder: border.copyWith(borderSide: BorderSide(color: colors.error, width: 1.6)),
    );
  }
}
