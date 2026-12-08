import 'package:material_ui/material_ui.dart';

abstract final class AppTheme {
  static const silver = Color(0xFFCECCCC);
  static const rosewood = Color(0xFF9D6381);
  static const lavenderBlush = Color(0xFFFDECEF);
  static const onyx = Color(0xFF0F110C);
  static const crimsonViolet = Color(0xFF612940);

  static final light = ThemeData(
    useMaterial3: true,
    fontFamily: 'Montserrat',
    colorScheme:
        const ColorScheme.light(
          primary: crimsonViolet,
          onPrimary: lavenderBlush,
          secondary: rosewood,
          onSecondary: onyx,
          surface: lavenderBlush,
          onSurface: onyx,
          error: crimsonViolet,
          onError: lavenderBlush,
        ).copyWith(
          primaryContainer: lavenderBlush,
          onPrimaryContainer: crimsonViolet,
          secondaryContainer: silver,
          onSecondaryContainer: onyx,
          tertiary: rosewood,
          onTertiary: onyx,
          tertiaryContainer: lavenderBlush,
          onTertiaryContainer: onyx,
          primaryFixed: lavenderBlush,
          primaryFixedDim: silver,
          onPrimaryFixed: crimsonViolet,
          onPrimaryFixedVariant: onyx,
          secondaryFixed: silver,
          secondaryFixedDim: silver,
          onSecondaryFixed: onyx,
          onSecondaryFixedVariant: onyx,
          tertiaryFixed: lavenderBlush,
          tertiaryFixedDim: silver,
          onTertiaryFixed: onyx,
          onTertiaryFixedVariant: onyx,
          errorContainer: lavenderBlush,
          onErrorContainer: crimsonViolet,
          surfaceDim: silver,
          surfaceBright: lavenderBlush,
          surfaceContainerLowest: lavenderBlush,
          surfaceContainerLow: lavenderBlush,
          surfaceContainer: lavenderBlush,
          surfaceContainerHigh: lavenderBlush,
          surfaceContainerHighest: silver,
          onSurfaceVariant: onyx,
          outline: silver,
          outlineVariant: silver,
          shadow: onyx,
          scrim: onyx,
          inverseSurface: crimsonViolet,
          onInverseSurface: lavenderBlush,
          inversePrimary: lavenderBlush,
          surfaceTint: lavenderBlush,
        ),
    scaffoldBackgroundColor: lavenderBlush,
    textTheme: const TextTheme(
      headlineMedium: TextStyle(
        fontWeight: FontWeight.w600,
        fontSize: 30,
        height: 1.3,
      ),
      headlineSmall: TextStyle(
        fontWeight: FontWeight.w600,
        fontSize: 24,
        height: 1.3,
      ),
      titleLarge: TextStyle(
        fontWeight: FontWeight.w600,
        fontSize: 20,
        height: 1.4,
      ),
      titleMedium: TextStyle(
        fontWeight: FontWeight.w600,
        fontSize: 16,
        height: 1.5,
      ),
      bodyLarge: TextStyle(fontSize: 16, height: 1.6),
      bodyMedium: TextStyle(fontSize: 14, height: 1.6),
      labelLarge: TextStyle(fontWeight: FontWeight.w600, fontSize: 14),
    ),
    appBarTheme: const AppBarThemeData(
      backgroundColor: lavenderBlush,
      foregroundColor: crimsonViolet,
      elevation: 0,
      scrolledUnderElevation: 0,
      surfaceTintColor: lavenderBlush,
      shape: Border(bottom: BorderSide(color: silver)),
    ),
    cardTheme: CardThemeData(
      elevation: 0,
      margin: EdgeInsets.zero,
      color: lavenderBlush,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(12),
        side: const BorderSide(color: silver),
      ),
    ),
    inputDecorationTheme: InputDecorationThemeData(
      filled: true,
      fillColor: lavenderBlush,
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 18),
      border: OutlineInputBorder(borderRadius: BorderRadius.circular(8)),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: silver),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: crimsonViolet, width: 2),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        elevation: 0,
        minimumSize: const Size(88, 48),
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 16),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(minimumSize: const Size(48, 48)),
    ),
    dividerTheme: const DividerThemeData(
      color: silver,
      space: 32,
      thickness: 1,
    ),
    dialogTheme: const DialogThemeData(elevation: 0),
  );
}
