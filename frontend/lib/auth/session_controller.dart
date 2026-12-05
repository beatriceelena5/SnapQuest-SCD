import 'dart:async';

import 'package:flutter/foundation.dart';

import '../models/user_profile.dart';
import '../services/profile_api.dart';
import 'authentication_service.dart';

enum SessionPhase { loading, signedOut, profile, error }

class SessionController extends ChangeNotifier {
  SessionController({required this.authentication, required this.profiles});

  final AuthenticationService authentication;
  final ProfileApi profiles;
  SessionPhase phase = SessionPhase.loading;
  UserProfile? profile;
  String? errorMessage;
  bool _disposed = false;
  bool _busy = false;

  bool get isAuthenticated => authentication.isAuthenticated;
  bool get isOrganizer =>
      isAuthenticated &&
      phase == SessionPhase.profile &&
      (profile?.roles.contains('organizer') ?? false);

  Future<void> initialize() => _run(() async {
    await authentication.initialize();
    if (isAuthenticated) {
      await _loadProfile();
    } else {
      phase = SessionPhase.signedOut;
    }
  });

  Future<void> login() => _run(() async {
    await authentication.login();
    // On web, same-page login continues in initialize() after the redirect.
    if (isAuthenticated) await _loadProfile();
  });

  Future<void> logout() => _run(() async {
    await authentication.logout();
    if (!isAuthenticated) phase = SessionPhase.signedOut;
  });

  Future<void> _loadProfile() async {
    final token = await authentication.accessToken();
    if (token == null || token.isEmpty) throw const ProfileApiException(401);
    await profiles.initialize(token);
    profile = await profiles.getCurrent(token);
    phase = SessionPhase.profile;
  }

  Future<void> _run(Future<void> Function() action) async {
    if (_busy || _disposed) return;
    _busy = true;
    phase = SessionPhase.loading;
    profile = null;
    errorMessage = null;
    notifyListeners();
    try {
      await action();
    } on ProfileApiException catch (error) {
      errorMessage = error.message;
      phase = SessionPhase.error;
    } catch (_) {
      errorMessage = 'Conexiunea sau autentificarea nu a putut fi finalizată. Încearcă din nou.';
      phase = SessionPhase.error;
    } finally {
      _busy = false;
      if (!_disposed) notifyListeners();
    }
  }

  @override
  void dispose() {
    _disposed = true;
    profiles.close();
    unawaited(authentication.dispose());
    super.dispose();
  }
}
