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
      return 'Title is required and must be at most 200 characters.';
    }
    if (description.trim().isEmpty || description.length > 5000) {
      return 'Description is required and must be at most 5,000 characters.';
    }
    if (publicVoteLimit < 1) {
      return 'Public Vote Limit must be at least 1.';
    }
    if (!registrationStartsAt.isBefore(registrationEndsAt)) {
      return 'Registration End must be after Registration Start.';
    }
    if (!judgingStartsAt.isBefore(judgingEndsAt)) {
      return 'Judging End must be after Judging Start.';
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

DateTime? localContestDateTime(
  int year,
  int month,
  int day,
  int hour,
  int minute,
) {
  final local = DateTime(year, month, day, hour, minute);
  if (local.year != year ||
      local.month != month ||
      local.day != day ||
      local.hour != hour ||
      local.minute != minute) {
    return null;
  }
  return local;
}

String formatLocalContestDate(DateTime value) {
  final local = value.toLocal();
  String two(int number) => number.toString().padLeft(2, '0');
  const months = [
    'Jan',
    'Feb',
    'Mar',
    'Apr',
    'May',
    'Jun',
    'Jul',
    'Aug',
    'Sep',
    'Oct',
    'Nov',
    'Dec',
  ];
  return '${two(local.day)} ${months[local.month - 1]} ${local.year}, ${two(local.hour)}:${two(local.minute)}';
}
