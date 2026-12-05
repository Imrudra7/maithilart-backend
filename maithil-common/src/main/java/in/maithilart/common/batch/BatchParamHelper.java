package in.maithilart.common.batch;

import java.util.Map;

/**
 * Shared parameter parsing helpers for {@link MaithilBatchJob} implementations.
 */
public final class BatchParamHelper {

	private BatchParamHelper() {
	}

	public static int getInt(Map<String, Object> params, String key, int defaultValue) {
		if (params == null || !params.containsKey(key) || params.get(key) == null) {
			return defaultValue;
		}
		Object val = params.get(key);
		if (val instanceof Number number) {
			return number.intValue();
		}
		try {
			return Integer.parseInt(String.valueOf(val).trim());
		} catch (NumberFormatException ex) {
			return defaultValue;
		}
	}

	public static int getIntAny(Map<String, Object> params, int defaultValue, String... keys) {
		if (params == null || keys == null) {
			return defaultValue;
		}
		for (String key : keys) {
			if (key != null && params.containsKey(key) && params.get(key) != null) {
				return getInt(params, key, defaultValue);
			}
		}
		return defaultValue;
	}

	public static boolean getBooleanAny(Map<String, Object> params, boolean defaultValue, String... keys) {
		if (params == null || keys == null) {
			return defaultValue;
		}
		for (String key : keys) {
			if (key != null && params.containsKey(key) && params.get(key) != null) {
				return getBoolean(params, key, defaultValue);
			}
		}
		return defaultValue;
	}

	public static long getLong(Map<String, Object> params, String key, long defaultValue) {
		if (params == null || !params.containsKey(key) || params.get(key) == null) {
			return defaultValue;
		}
		Object val = params.get(key);
		if (val instanceof Number number) {
			return number.longValue();
		}
		try {
			return Long.parseLong(String.valueOf(val).trim());
		} catch (NumberFormatException ex) {
			return defaultValue;
		}
	}

	public static boolean getBoolean(Map<String, Object> params, String key, boolean defaultValue) {
		if (params == null || !params.containsKey(key) || params.get(key) == null) {
			return defaultValue;
		}
		Object val = params.get(key);
		if (val instanceof Boolean bool) {
			return bool;
		}
		String str = String.valueOf(val).trim();
		if ("true".equalsIgnoreCase(str)) {
			return true;
		}
		if ("false".equalsIgnoreCase(str)) {
			return false;
		}
		return defaultValue;
	}

	public static String getString(Map<String, Object> params, String key, String defaultValue) {
		if (params == null || !params.containsKey(key) || params.get(key) == null) {
			return defaultValue;
		}
		String str = String.valueOf(params.get(key)).trim();
		return str.isEmpty() ? defaultValue : str;
	}
}
