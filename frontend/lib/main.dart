import 'dart:async';

import 'package:flutter/semantics.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import 'app.dart';
import 'auth/oidc_authentication_service.dart';
import 'auth/session_controller.dart';
import 'config/app_config.dart';
import 'services/profile_api.dart';
import 'services/contest_api.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  // Keep the web accessibility tree available to keyboard and assistive tools.
  SemanticsBinding.instance.ensureSemantics();
  final config = AppConfig.fromEnvironment();
  final controller = SessionController(
    authentication: OidcAuthenticationService(config),
    profiles: ProfileApi(baseUri: config.contestApi, client: http.Client()),
  );
  runApp(
    SnapQuestApp(
      controller: controller,
      contests: ContestApi(baseUri: config.contestApi, client: http.Client()),
    ),
  );
  unawaited(controller.initialize());
}
