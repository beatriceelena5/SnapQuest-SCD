import 'package:material_ui/material_ui.dart';

import 'auth/session_controller.dart';
import 'pages/login_page.dart';
import 'pages/profile_page.dart';

class SnapQuestApp extends StatelessWidget {
  const SnapQuestApp({super.key, required this.controller});
  final SessionController controller;

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'SnapQuest',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xFF315CE7)),
      scaffoldBackgroundColor: const Color(0xFFF4F6FC),
      inputDecorationTheme: const InputDecorationTheme(
        border: OutlineInputBorder(),
      ),
    ),
    home: ListenableBuilder(
      listenable: controller,
      builder: (context, _) => Scaffold(
        appBar: AppBar(
          title: const Text('SnapQuest'),
          actions: [
            if (controller.isAuthenticated &&
                controller.phase != SessionPhase.loading)
              Padding(
                padding: const EdgeInsets.only(right: 16),
                child: TextButton.icon(
                  onPressed: controller.logout,
                  icon: const Icon(Icons.logout),
                  label: const Text('Logout'),
                ),
              ),
          ],
        ),
        body: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 520),
              child: Card(
                child: Padding(
                  padding: const EdgeInsets.all(32),
                  child: _content(context),
                ),
              ),
            ),
          ),
        ),
      ),
    ),
  );

  Widget _content(BuildContext context) => switch (controller.phase) {
    SessionPhase.signedOut => LoginPage(onLogin: controller.login),
    SessionPhase.profile => ProfilePage(profile: controller.profile!),
    SessionPhase.loading => const Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        CircularProgressIndicator(),
        SizedBox(height: 24),
        Text('Se încarcă sesiunea și profilul…'),
      ],
    ),
    SessionPhase.error => Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Icon(
          Icons.error_outline,
          size: 42,
          color: Theme.of(context).colorScheme.error,
        ),
        const SizedBox(height: 20),
        Text(controller.errorMessage!, textAlign: TextAlign.center),
        const SizedBox(height: 24),
        FilledButton(
          onPressed: controller.initialize,
          child: const Text('Încearcă din nou'),
        ),
      ],
    ),
  };
}
