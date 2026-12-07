import 'package:material_ui/material_ui.dart';

class LoginPage extends StatelessWidget {
  const LoginPage({super.key, required this.onLogin});
  final VoidCallback onLogin;

  @override
  Widget build(BuildContext context) => Column(
    mainAxisSize: MainAxisSize.min,
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      Image.asset(
        'assets/brand/snapquest-icon.png',
        width: 96,
        height: 96,
        fit: BoxFit.contain,
        semanticLabel: 'SnapQuest camera',
      ),
      const SizedBox(height: 24),
      Text(
        'Welcome to SnapQuest',
        textAlign: TextAlign.center,
        style: Theme.of(context).textTheme.headlineSmall,
      ),
      const SizedBox(height: 12),
      const Text(
        'A place for photography and creative challenges.',
        textAlign: TextAlign.center,
      ),
      const SizedBox(height: 32),
      FilledButton.icon(
        key: const Key('login-button'),
        onPressed: onLogin,
        icon: const Icon(Icons.login),
        label: const Text('Login'),
      ),
      const SizedBox(height: 16),
      const Text('Sign in to view your profile.', textAlign: TextAlign.center),
    ],
  );
}
