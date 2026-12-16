import 'package:flutter/material.dart';

import '../theme/app_color_scheme.dart';

/// Rectangle gris qui « respire » : remplace une roue qui tourne dans le vide pendant le chargement, en gardant
/// la forme de ce qui va apparaître.
class SkeletonBox extends StatefulWidget {
  final double? width;
  final double height;
  final double radius;

  const SkeletonBox({super.key, this.width, required this.height, this.radius = 12});

  @override
  State<SkeletonBox> createState() => _SkeletonBoxState();
}

class _SkeletonBoxState extends State<SkeletonBox> with SingleTickerProviderStateMixin {
  late final AnimationController _controller =
      AnimationController(vsync: this, duration: const Duration(milliseconds: 1000))..repeat(reverse: true);

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final base = context.colors.border;
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) => Container(
        width: widget.width,
        height: widget.height,
        decoration: BoxDecoration(
          color: base.withValues(alpha: 0.35 + 0.35 * _controller.value),
          borderRadius: BorderRadius.circular(widget.radius),
        ),
      ),
    );
  }
}

/// Grille de cartes produit factices (2 colonnes) pendant le chargement d'une liste de produits.
class ProductGridSkeleton extends StatelessWidget {
  final int count;
  const ProductGridSkeleton({super.key, this.count = 6});

  @override
  Widget build(BuildContext context) {
    return GridView.count(
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      crossAxisCount: 2,
      mainAxisSpacing: 12,
      crossAxisSpacing: 12,
      childAspectRatio: 0.72,
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      children: List.generate(
        count,
        (_) => const Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: SkeletonBox(height: double.infinity)),
            SizedBox(height: 8),
            SkeletonBox(width: 120, height: 12, radius: 6),
            SizedBox(height: 6),
            SkeletonBox(width: 70, height: 12, radius: 6),
          ],
        ),
      ),
    );
  }
}

/// Écran d'accueil factice : bannière, pastilles de catégories, grille de produits.
class HomeSkeleton extends StatelessWidget {
  const HomeSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return SingleChildScrollView(
      physics: const NeverScrollableScrollPhysics(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const SizedBox(height: 16),
          const Padding(padding: EdgeInsets.symmetric(horizontal: 16), child: SkeletonBox(height: 140, radius: 18)),
          const SizedBox(height: 24),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Row(
              children: List.generate(
                4,
                (_) => const Padding(
                  padding: EdgeInsets.only(right: 12),
                  child: SkeletonBox(width: 64, height: 64, radius: 32),
                ),
              ),
            ),
          ),
          const SizedBox(height: 24),
          const ProductGridSkeleton(),
        ],
      ),
    );
  }
}

/// Remplace la roue qui tourne dans le vide, partout où un écran attend ses données : quelques lignes grises
/// qui « respirent », à la forme d'une liste.
class LoadingView extends StatelessWidget {
  const LoadingView({super.key});

  @override
  Widget build(BuildContext context) {
    return Center(
      child: SingleChildScrollView(
        physics: const NeverScrollableScrollPhysics(),
        padding: const EdgeInsets.all(24),
        child: SizedBox(
          width: 320,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: List.generate(
              4,
              (_) => const Padding(
                padding: EdgeInsets.only(bottom: 16),
                child: Row(
                  children: [
                    SkeletonBox(width: 48, height: 48, radius: 24),
                    SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          SkeletonBox(height: 12, radius: 6),
                          SizedBox(height: 8),
                          SkeletonBox(width: 120, height: 12, radius: 6),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
