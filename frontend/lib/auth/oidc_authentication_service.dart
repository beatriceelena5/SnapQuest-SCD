import 'package:oidc/oidc.dart';
import 'package:oidc_web_core/oidc_web_core.dart';

import '../config/app_config.dart';
import 'authentication_service.dart';

class OidcAuthenticationService implements AuthenticationService {
  OidcAuthenticationService(this.config);

  final AppConfig config;
  final OidcWebStore _store = const OidcWebStore(
    encryption: OidcWebStoreEncryption.required,
  );
  OidcUserManager? _manager;

  @override
  bool get isAuthenticated => _manager?.currentUser != null;

  @override
  Future<void> initialize() async {
    await _manager?.dispose();
    final manager = OidcUserManager.lazy(
      discoveryDocumentUri: OidcUtils.getOpenIdConfigWellKnownUri(
        config.issuer,
      ),
      clientCredentials: const OidcClientAuthentication.none(
        clientId: AppConfig.clientId,
      ),
      store: _store,
      settings: OidcUserManagerSettings(
        redirectUri: config.callbackUri,
        postLogoutRedirectUri: config.callbackUri,
        expectedIssuer: config.issuer,
        initMode: OidcInitMode.blockingValidate,
        scope: const ['openid', 'profile', 'email'],
        options: const OidcPlatformSpecificOptions(
          web: OidcPlatformSpecificOptions_Web(
            navigationMode:
                OidcPlatformSpecificOptions_Web_NavigationMode.samePage,
          ),
        ),
      ),
    );
    _manager = manager;
    try {
      await manager.init().timeout(const Duration(seconds: 25));
    } catch (_) {
      // Discard rejected callback state through the library's store API. A new
      // attempt must not replay an authorization error or reuse a consumed code.
      final responses = await _store.getStatesWithResponses();
      for (final state in responses.keys) {
        await _store.removeStateResponseData(state);
        await _store.setStateCodeVerifier(state: state, codeVerifier: null);
        await _store.setStateData(state: state, stateData: null);
      }
      await manager.dispose();
      _manager = null;
      rethrow;
    }
  }

  @override
  Future<void> login() async {
    await _manager!.loginAuthorizationCodeFlow(originalUri: config.appUri);
  }

  @override
  Future<void> logout() async {
    await _manager!.logout(originalUri: config.appUri);
  }

  @override
  Future<String?> accessToken() => _manager!.getAccessToken();

  @override
  Future<void> dispose() async => _manager?.dispose();
}
