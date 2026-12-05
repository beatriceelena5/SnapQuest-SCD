import 'package:material_ui/material_ui.dart';

import '../models/user_profile.dart';

class ProfilePage extends StatelessWidget {
  const ProfilePage({super.key, required this.profile});
  final UserProfile profile;

  @override
  Widget build(BuildContext context) => Column(
    mainAxisSize: MainAxisSize.min,
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Icon(
        Icons.account_circle_outlined,
        size: 52,
        color: Theme.of(context).colorScheme.primary,
      ),
      const SizedBox(height: 20),
      Text('Profilul meu', style: Theme.of(context).textTheme.headlineSmall),
      const SizedBox(height: 28),
      Text('Username', style: Theme.of(context).textTheme.labelLarge),
      const SizedBox(height: 6),
      Semantics(
        label: 'Username: ${profile.username ?? 'Indisponibil'}',
        excludeSemantics: true,
        child: SelectableText(profile.username ?? 'Indisponibil'),
      ),
      const SizedBox(height: 20),
      Text('Email', style: Theme.of(context).textTheme.labelLarge),
      const SizedBox(height: 6),
      Semantics(
        label: 'Email: ${profile.email ?? 'Indisponibil'}',
        excludeSemantics: true,
        child: SelectableText(profile.email ?? 'Indisponibil'),
      ),
      const SizedBox(height: 20),
      Text('Roluri', style: Theme.of(context).textTheme.labelLarge),
      const SizedBox(height: 8),
      Wrap(
        spacing: 8,
        runSpacing: 8,
        children: [for (final role in profile.roles) Chip(label: Text(role))],
      ),
    ],
  );
}
