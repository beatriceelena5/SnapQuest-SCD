import 'package:material_ui/material_ui.dart';

class LoginPage extends StatelessWidget {
  const LoginPage({super.key, required this.onLogin});
  final VoidCallback onLogin;

  @override
  Widget build(BuildContext context) => Column(
    mainAxisSize: MainAxisSize.min,
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      Icon(
        Icons.photo_camera_outlined,
        size: 52,
        color: Theme.of(context).colorScheme.primary,
      ),
      const SizedBox(height: 24),
      Text(
        'Bine ai venit în SnapQuest',
        textAlign: TextAlign.center,
        style: Theme.of(context).textTheme.headlineSmall,
      ),
      const SizedBox(height: 12),
      const Text(
        'Autentifică-te pentru a-ți consulta profilul.',
        textAlign: TextAlign.center,
      ),
      const SizedBox(height: 32),
      FilledButton.icon(
        onPressed: onLogin,
        icon: const Icon(Icons.login),
        label: const Text('Login'),
      ),
      const SizedBox(height: 16),
      const Text(
        'Vei continua autentificarea în Keycloak.',
        textAlign: TextAlign.center,
      ),
    ],
  );
}
