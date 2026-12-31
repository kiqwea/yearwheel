package dev.yearwheel.calendar;

import java.util.Locale;

public enum Season {
	SPRING, SUMMER, AUTUMN, WINTER;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "yearwheel.season." + id();
	}
}
