class ContestDraft {
  const ContestDraft({
    required this.title,
    required this.description,
    required this.registrationStartsAt,
    required this.registrationEndsAt,
    required this.judgingStartsAt,
    required this.judgingEndsAt,
    required this.publicVoteLimit,
    required this.allowParticipantVoting,
  });

  final String title;
  final String description;
  final DateTime registrationStartsAt;
  final DateTime registrationEndsAt;
  final DateTime judgingStartsAt;
  final DateTime judgingEndsAt;
  final int publicVoteLimit;
  final bool allowParticipantVoting;

  String? get validationError {
    if (title.trim().isEmpty || title.length > 200) {
      return 'Titlul este obligatoriu și are maximum 200 de caractere.';
    }
    if (description.trim().isEmpty || description.length > 5000) {
      return 'Descrierea este obligatorie și are maximum 5.000 de caractere.';
    }
    if (publicVoteLimit < 1) {
      return 'Limita voturilor trebuie să fie cel puțin 1.';
    }
    if (!registrationStartsAt.isBefore(registrationEndsAt)) {
      return 'Sfârșitul înscrierilor trebuie să fie după începutul înscrierilor.';
    }
    if (!judgingStartsAt.isBefore(judgingEndsAt)) {
      return 'Sfârșitul jurizării trebuie să fie după începutul jurizării.';
    }
    return null;
  }

  Map<String, Object> toJson() => {
    'title': title,
    'description': description,
    'registrationStartsAt': registrationStartsAt.toUtc().toIso8601String(),
    'registrationEndsAt': registrationEndsAt.toUtc().toIso8601String(),
    'judgingStartsAt': judgingStartsAt.toUtc().toIso8601String(),
    'judgingEndsAt': judgingEndsAt.toUtc().toIso8601String(),
    'publicVoteLimit': publicVoteLimit,
    'allowParticipantVoting': allowParticipantVoting,
  };
}

class Contest {
  const Contest({
    required this.id,
    required this.organizerId,
    required this.data,
  });
  factory Contest.fromJson(Map<String, dynamic> json) => Contest(
    id: json['id'] as String,
    organizerId: json['organizerId'] as String,
    data: ContestDraft(
      title: json['title'] as String,
      description: json['description'] as String,
      registrationStartsAt: DateTime.parse(
        json['registrationStartsAt'] as String,
      ),
      registrationEndsAt: DateTime.parse(json['registrationEndsAt'] as String),
      judgingStartsAt: DateTime.parse(json['judgingStartsAt'] as String),
      judgingEndsAt: DateTime.parse(json['judgingEndsAt'] as String),
      publicVoteLimit: json['publicVoteLimit'] as int,
      allowParticipantVoting: json['allowParticipantVoting'] as bool,
    ),
  );
  final String id;
  final String organizerId;
  final ContestDraft data;
}

DateTime? parseLocalContestDate(String value) {
  final match = RegExp(r'^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})$')
      .firstMatch(value.trim());
  if (match == null) return null;
  final parts = [
    for (var index = 1; index <= 5; index++) int.parse(match.group(index)!),
  ];
  final local = DateTime(parts[0], parts[1], parts[2], parts[3], parts[4]);
  if (local.year != parts[0] ||
      local.month != parts[1] ||
      local.day != parts[2] ||
      local.hour != parts[3] ||
      local.minute != parts[4]) {
    return null;
  }
  return local;
}

String formatLocalContestDate(DateTime value) {
  final local = value.toLocal();
  String two(int number) => number.toString().padLeft(2, '0');
  return '${two(local.day)}.${two(local.month)}.${local.year} ${two(local.hour)}:${two(local.minute)}';
}
