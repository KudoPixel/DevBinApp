package com.example.core.completion;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic JVM & Android Runtime Class Introspector.
 * Responsibility: Resolve classes from standard Java/Android packages or explicit imports
 * using non-initializing Class.forName(..., false, classLoader) and dynamically extract
 * all real public methods, fields, parameter signatures, and return types with O(1) in-memory caching.
 */
public final class RuntimeClassIntrospector {

    private static final String[] STANDARD_LOOKUP_PACKAGES = {
            "java.lang",
            "java.util",
            "java.io",
            "java.nio",
            "java.nio.file",
            "java.nio.charset",
            "java.net",
            "java.math",
            "java.time",
            "java.time.format",
            "java.util.concurrent",
            "java.util.concurrent.atomic",
            "java.util.regex",
            "java.util.stream",
            "java.util.function",
            "java.security",
            "android.app",
            "android.content",
            "android.content.res",
            "android.content.pm",
            "android.os",
            "android.view",
            "android.widget",
            "android.graphics",
            "android.graphics.drawable",
            "android.net",
            "android.util",
            "android.text",
            "android.webkit",
            "org.json"
    };

    public static final class ClassMemberIndex {
        public final String fqcn;
        public final String simpleName;
        public final String kindLabel;
        public final List<CompletionCandidate> instanceMembers;
        public final List<CompletionCandidate> staticMembers;
        public final Map<String, String> memberReturnTypeFqcn;

        public ClassMemberIndex(
                String fqcn,
                String simpleName,
                String kindLabel,
                List<CompletionCandidate> instanceMembers,
                List<CompletionCandidate> staticMembers,
                Map<String, String> memberReturnTypeFqcn
        ) {
            this.fqcn = fqcn;
            this.simpleName = simpleName;
            this.kindLabel = kindLabel;
            this.instanceMembers = instanceMembers;
            this.staticMembers = staticMembers;
            this.memberReturnTypeFqcn = memberReturnTypeFqcn;
        }
    }

    private static final RuntimeClassIntrospector INSTANCE = new RuntimeClassIntrospector();

    private final ConcurrentHashMap<String, ClassMemberIndex> indexByFqcn = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> shortNameToFqcnCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> negativeLookupCache = new ConcurrentHashMap<>();

    public static RuntimeClassIntrospector getInstance() {
        return INSTANCE;
    }

    private RuntimeClassIntrospector() {
    }

    /**
     * Resolves a simple class name or FQCN to a real loaded/loadable Class FQCN
     * using explicit imports first, then standard Java/Android packages.
     */
    public String resolveClassFqcn(String nameOrFqcn, Map<String, String> fileImports, String currentPackage) {
        if (nameOrFqcn == null || nameOrFqcn.isEmpty()) {
            return "";
        }
        String cleaned = stripGenericsAndArray(nameOrFqcn.trim());
        if (cleaned.isEmpty()) {
            return "";
        }

        // 1. Direct FQCN
        if (cleaned.contains(".")) {
            Class<?> direct = tryLoadClass(cleaned);
            if (direct != null) {
                return direct.getName();
            }
        }

        // 2. Explicit file import match
        if (fileImports != null) {
            String importedFqcn = fileImports.get(cleaned);
            if (importedFqcn != null) {
                Class<?> importedClass = tryLoadClass(importedFqcn);
                return importedClass != null ? importedClass.getName() : importedFqcn;
            }
        }

        // 3. Cached short-name lookup
        String cachedFqcn = shortNameToFqcnCache.get(cleaned);
        if (cachedFqcn != null) {
            return cachedFqcn;
        }
        if (Boolean.TRUE.equals(negativeLookupCache.get(cleaned))) {
            return "";
        }

        // 4. Current package
        if (currentPackage != null && !currentPackage.isEmpty()) {
            Class<?> samePkg = tryLoadClass(currentPackage + "." + cleaned);
            if (samePkg != null) {
                shortNameToFqcnCache.put(cleaned, samePkg.getName());
                return samePkg.getName();
            }
        }

        // 5. Probe standard Java & Android runtime packages
        for (String pkg : STANDARD_LOOKUP_PACKAGES) {
            String candidateFqcn = pkg + "." + cleaned;
            Class<?> found = tryLoadClass(candidateFqcn);
            if (found != null && Modifier.isPublic(found.getModifiers())) {
                shortNameToFqcnCache.put(cleaned, found.getName());
                return found.getName();
            }
        }

        negativeLookupCache.put(cleaned, Boolean.TRUE);
        return "";
    }

    /**
     * Introspects all public methods and fields of the given class FQCN via runtime reflection.
     */
    public ClassMemberIndex introspectClass(String fqcn) {
        if (fqcn == null || fqcn.isEmpty()) {
            return null;
        }
        ClassMemberIndex existing = indexByFqcn.get(fqcn);
        if (existing != null) {
            return existing;
        }

        Class<?> clazz = tryLoadClass(fqcn);
        if (clazz == null) {
            return null;
        }

        String canonicalFqcn = clazz.getName().replace('$', '.');
        String simpleName = clazz.getSimpleName();
        String kindLabel = clazz.isAnnotation() ? "annotation"
                : clazz.isEnum() ? "enum"
                : clazz.isInterface() ? "interface"
                : "class";

        List<CompletionCandidate> instanceMembers = new ArrayList<>();
        List<CompletionCandidate> staticMembers = new ArrayList<>();
        Map<String, String> returnTypes = new LinkedHashMap<>();

        // 1. Public fields (including inherited public constants/fields)
        try {
            Field[] fields = clazz.getFields();
            for (Field field : fields) {
                int mods = field.getModifiers();
                if (!Modifier.isPublic(mods) || field.isSynthetic()) {
                    continue;
                }
                String fName = field.getName();
                Class<?> fType = field.getType();
                String fTypeSimple = formatTypeSimpleName(fType);
                boolean isStatic = Modifier.isStatic(mods);
                String ownerSimple = field.getDeclaringClass().getSimpleName();
                String detail = ownerSimple + "." + fName + " : " + fTypeSimple;
                int baseScore = isStatic ? 185 : 182;

                CompletionCandidate candidate = new CompletionCandidate(
                        fName,
                        fName,
                        detail,
                        fTypeSimple,
                        SuggestionKind.FIELD,
                        0,
                        baseScore
                );
                returnTypes.put(fName, fType.getName());
                if (isStatic) {
                    staticMembers.add(candidate);
                }
                instanceMembers.add(candidate);
            }
        } catch (Throwable ignored) {
        }

        // 2. Public methods (including inherited public methods from supertypes/interfaces)
        try {
            Method[] methods = clazz.getMethods();
            Map<String, CompletionCandidate> deduplicatedInstance = new LinkedHashMap<>();
            Map<String, CompletionCandidate> deduplicatedStatic = new LinkedHashMap<>();

            for (Method method : methods) {
                int mods = method.getModifiers();
                if (!Modifier.isPublic(mods) || method.isBridge() || method.isSynthetic()) {
                    continue;
                }
                String mName = method.getName();
                Class<?> declaring = method.getDeclaringClass();
                boolean isObjectMethod = declaring == Object.class;
                if (isObjectMethod && (mName.equals("wait") || mName.equals("notify") || mName.equals("notifyAll"))) {
                    continue;
                }

                Class<?>[] paramTypes = method.getParameterTypes();
                Class<?> returnType = method.getReturnType();
                String returnSimple = formatTypeSimpleName(returnType);
                boolean isStatic = Modifier.isStatic(mods);

                StringBuilder sigBuilder = new StringBuilder();
                sigBuilder.append(declaring.getSimpleName()).append('.').append(mName).append('(');
                for (int i = 0; i < paramTypes.length; i++) {
                    if (i > 0) sigBuilder.append(", ");
                    String type = formatTypeSimpleName(paramTypes[i]);
                    if (method.isVarArgs() && i == paramTypes.length - 1 && type.endsWith("[]")) {
                        type = type.substring(0, type.length()-2) + "...";
                    }
                    sigBuilder.append(type);
                    String name = reflectedParameterName(method, i);
                    if (!name.isEmpty()) sigBuilder.append(' ').append(name);
                }
                sigBuilder.append(')');

                String insertText = mName + "()";
                int cursorBackOffset = paramTypes.length > 0 ? 1 : 0;

                // Prioritize methods declared directly on the target class and high-utility SDK methods
                int baseScore = computeMethodPriority(clazz, declaring, mName, isObjectMethod);

                // Equal arity does not imply equal overloads.
                String dedupKey = mName + java.util.Arrays.toString(paramTypes);
                CompletionCandidate candidate = new CompletionCandidate(
                        mName,
                        insertText,
                        sigBuilder.toString(),
                        returnSimple,
                        SuggestionKind.METHOD,
                        cursorBackOffset,
                        baseScore
                );

                returnTypes.putIfAbsent(mName, returnType.getName());
                if (isStatic) {
                    deduplicatedStatic.putIfAbsent(dedupKey, candidate);
                }
                deduplicatedInstance.putIfAbsent(dedupKey, candidate);
            }

            instanceMembers.addAll(deduplicatedInstance.values());
            staticMembers.addAll(deduplicatedStatic.values());
        } catch (Throwable ignored) {
        }

        ClassMemberIndex built = new ClassMemberIndex(
                canonicalFqcn,
                simpleName,
                kindLabel,
                Collections.unmodifiableList(instanceMembers),
                Collections.unmodifiableList(staticMembers),
                Collections.unmodifiableMap(returnTypes)
        );
        indexByFqcn.put(fqcn, built);
        indexByFqcn.put(canonicalFqcn, built);
        return built;
    }

    /**
     * Resolves the return type or field type FQCN of a member on `ownerFqcn` for chained calls
     * such as `System.out.println` or `new StringBuilder().append("x").toString()`.
     */
    public String resolveMemberTypeFqcn(String ownerFqcn, String memberName) {
        ClassMemberIndex idx = introspectClass(ownerFqcn);
        if (idx == null || memberName == null) {
            return "";
        }
        String cleanMember = memberName;
        int parenIdx = cleanMember.indexOf('(');
        if (parenIdx >= 0) {
            cleanMember = cleanMember.substring(0, parenIdx).trim();
        }
        String typeFqcn = idx.memberReturnTypeFqcn.get(cleanMember);
        return typeFqcn != null ? typeFqcn : "";
    }

    private volatile List<CompletionCandidate> cachedDiscoverableClasses;
    private volatile boolean androidJarIndexed = false;

    private static final String[] DISCOVERABLE_SDK_TYPES = {
            // java.lang
            "java.lang.Object", "java.lang.String", "java.lang.StringBuilder", "java.lang.StringBuffer",
            "java.lang.CharSequence", "java.lang.Comparable", "java.lang.Iterable",
            "java.lang.System", "java.lang.Runtime", "java.lang.Process", "java.lang.ProcessBuilder",
            "java.lang.Math", "java.lang.StrictMath", "java.lang.Thread", "java.lang.ThreadLocal", "java.lang.Runnable",
            "java.lang.Number", "java.lang.Integer", "java.lang.Long", "java.lang.Double", "java.lang.Float",
            "java.lang.Boolean", "java.lang.Character", "java.lang.Byte", "java.lang.Short", "java.lang.Void",
            "java.lang.Class", "java.lang.ClassLoader", "java.lang.Package", "java.lang.Enum",
            "java.lang.Throwable", "java.lang.Error", "java.lang.Exception", "java.lang.RuntimeException",
            "java.lang.IllegalArgumentException", "java.lang.IllegalStateException", "java.lang.NullPointerException",
            "java.lang.IndexOutOfBoundsException", "java.lang.NumberFormatException", "java.lang.UnsupportedOperationException",
            "java.lang.InterruptedException", "java.lang.SecurityException", "java.lang.ArithmeticException",
            // java.util
            "java.util.Collection", "java.util.List", "java.util.ArrayList", "java.util.LinkedList", "java.util.Vector", "java.util.Stack",
            "java.util.Queue", "java.util.Deque", "java.util.ArrayDeque", "java.util.PriorityQueue",
            "java.util.Map", "java.util.HashMap", "java.util.LinkedHashMap", "java.util.TreeMap", "java.util.WeakHashMap", "java.util.EnumMap",
            "java.util.Set", "java.util.HashSet", "java.util.LinkedHashSet", "java.util.TreeSet", "java.util.EnumSet",
            "java.util.Iterator", "java.util.ListIterator", "java.util.Comparator",
            "java.util.Collections", "java.util.Arrays", "java.util.Objects", "java.util.Optional",
            "java.util.UUID", "java.util.Scanner", "java.util.Random", "java.util.Date", "java.util.Calendar",
            "java.util.GregorianCalendar", "java.util.TimeZone", "java.util.Locale", "java.util.Properties",
            "java.util.BitSet", "java.util.StringTokenizer", "java.util.Timer", "java.util.TimerTask", "java.util.Base64",
            // java.io & java.nio
            "java.io.File", "java.io.FileDescriptor", "java.io.RandomAccessFile", "java.io.Serializable", "java.io.Closeable", "java.io.Flushable",
            "java.io.InputStream", "java.io.OutputStream", "java.io.FileInputStream", "java.io.FileOutputStream",
            "java.io.BufferedInputStream", "java.io.BufferedOutputStream", "java.io.DataInputStream", "java.io.DataOutputStream",
            "java.io.ObjectInputStream", "java.io.ObjectOutputStream", "java.io.ByteArrayInputStream", "java.io.ByteArrayOutputStream",
            "java.io.Reader", "java.io.Writer", "java.io.FileReader", "java.io.FileWriter",
            "java.io.BufferedReader", "java.io.BufferedWriter", "java.io.InputStreamReader", "java.io.OutputStreamWriter",
            "java.io.StringReader", "java.io.StringWriter", "java.io.PrintWriter", "java.io.PrintStream",
            "java.io.IOException", "java.io.FileNotFoundException", "java.io.EOFException",
            "java.nio.charset.Charset", "java.nio.charset.StandardCharsets", "java.nio.Buffer", "java.nio.ByteBuffer",
            "java.nio.CharBuffer", "java.nio.IntBuffer", "java.nio.FloatBuffer", "java.nio.channels.FileChannel",
            // java.net, java.math, java.text, java.time, java.security, java.util.concurrent, java.util.regex, java.util.zip
            "java.net.URL", "java.net.URI", "java.net.URLConnection", "java.net.HttpURLConnection",
            "java.net.URLEncoder", "java.net.URLDecoder", "java.net.InetAddress", "java.net.InetSocketAddress",
            "java.net.Socket", "java.net.ServerSocket", "java.net.DatagramSocket", "java.net.DatagramPacket",
            "java.math.BigDecimal", "java.math.BigInteger", "java.math.RoundingMode", "java.math.MathContext",
            "java.text.DateFormat", "java.text.SimpleDateFormat", "java.text.NumberFormat", "java.text.DecimalFormat",
            "java.time.LocalDate", "java.time.LocalTime", "java.time.LocalDateTime", "java.time.ZonedDateTime",
            "java.time.Instant", "java.time.Duration", "java.time.Period", "java.time.ZoneId", "java.time.format.DateTimeFormatter",
            "java.security.MessageDigest", "java.security.SecureRandom", "java.security.KeyStore", "java.security.KeyPair", "java.security.KeyPairGenerator",
            "javax.crypto.Cipher", "javax.crypto.Mac", "javax.crypto.SecretKey", "javax.crypto.spec.SecretKeySpec", "javax.crypto.spec.IvParameterSpec",
            "java.util.concurrent.Executor", "java.util.concurrent.Executors", "java.util.concurrent.ExecutorService",
            "java.util.concurrent.ScheduledExecutorService", "java.util.concurrent.Future", "java.util.concurrent.CompletableFuture",
            "java.util.concurrent.Callable", "java.util.concurrent.TimeUnit", "java.util.concurrent.CountDownLatch",
            "java.util.concurrent.Semaphore", "java.util.concurrent.CyclicBarrier", "java.util.concurrent.ConcurrentHashMap",
            "java.util.concurrent.CopyOnWriteArrayList", "java.util.concurrent.BlockingQueue", "java.util.concurrent.LinkedBlockingQueue",
            "java.util.concurrent.locks.ReentrantLock", "java.util.concurrent.atomic.AtomicBoolean",
            "java.util.concurrent.atomic.AtomicInteger", "java.util.concurrent.atomic.AtomicLong", "java.util.concurrent.atomic.AtomicReference",
            "java.util.regex.Pattern", "java.util.regex.Matcher",
            "java.util.zip.ZipFile", "java.util.zip.ZipEntry", "java.util.zip.ZipInputStream", "java.util.zip.ZipOutputStream",
            "java.util.zip.GZIPInputStream", "java.util.zip.GZIPOutputStream",
            // Android SDK - app, content, os
            "android.app.Activity", "android.app.Application", "android.app.Service", "android.app.IntentService",
            "android.app.Dialog", "android.app.AlertDialog", "android.app.ProgressDialog", "android.app.DatePickerDialog", "android.app.TimePickerDialog",
            "android.app.Notification", "android.app.NotificationManager", "android.app.NotificationChannel",
            "android.app.PendingIntent", "android.app.AlarmManager", "android.app.DownloadManager", "android.app.ActivityManager", "android.app.KeyguardManager",
            "android.content.Context", "android.content.ContextWrapper", "android.content.Intent", "android.content.IntentFilter",
            "android.content.BroadcastReceiver", "android.content.ServiceConnection", "android.content.ComponentName",
            "android.content.SharedPreferences", "android.content.ContentResolver", "android.content.ContentValues",
            "android.content.ContentProvider", "android.content.ClipboardManager", "android.content.ClipData",
            "android.content.pm.PackageManager", "android.content.pm.PackageInfo", "android.content.pm.ApplicationInfo", "android.content.pm.ResolveInfo",
            "android.content.res.Resources", "android.content.res.AssetManager", "android.content.res.Configuration",
            "android.content.res.ColorStateList", "android.content.res.TypedArray",
            "android.os.Bundle", "android.os.PersistableBundle", "android.os.Handler", "android.os.HandlerThread",
            "android.os.Looper", "android.os.Message", "android.os.Build", "android.os.Environment", "android.os.StatFs",
            "android.os.Process", "android.os.SystemClock", "android.os.CountDownTimer", "android.os.VibrationEffect",
            "android.os.Vibrator", "android.os.PowerManager", "android.os.BatteryManager", "android.os.Parcel", "android.os.Parcelable", "android.os.IBinder",
            // Android SDK - view & widget
            "android.view.View", "android.view.ViewGroup", "android.view.ViewParent", "android.view.ViewStub",
            "android.view.LayoutInflater", "android.view.Window", "android.view.WindowManager", "android.view.Display",
            "android.view.Gravity", "android.view.KeyEvent", "android.view.MotionEvent", "android.view.GestureDetector",
            "android.view.ScaleGestureDetector", "android.view.SurfaceView", "android.view.TextureView", "android.view.SurfaceHolder",
            "android.view.Menu", "android.view.MenuItem", "android.view.MenuInflater", "android.view.ContextMenu", "android.view.ActionMode",
            "android.view.ViewTreeObserver", "android.view.WindowInsets", "android.view.inputmethod.InputMethodManager",
            "android.view.animation.Animation", "android.view.animation.AnimationUtils", "android.view.animation.AlphaAnimation",
            "android.view.animation.ScaleAnimation", "android.view.animation.TranslateAnimation", "android.view.animation.RotateAnimation",
            "android.animation.ValueAnimator", "android.animation.ObjectAnimator", "android.animation.AnimatorSet", "android.animation.AnimatorListenerAdapter",
            "android.widget.TextView", "android.widget.Button", "android.widget.EditText", "android.widget.AutoCompleteTextView",
            "android.widget.ImageView", "android.widget.ImageButton", "android.widget.CheckBox", "android.widget.RadioButton",
            "android.widget.RadioGroup", "android.widget.Switch", "android.widget.ToggleButton", "android.widget.CompoundButton",
            "android.widget.ProgressBar", "android.widget.SeekBar", "android.widget.RatingBar", "android.widget.Spinner",
            "android.widget.LinearLayout", "android.widget.RelativeLayout", "android.widget.FrameLayout", "android.widget.TableLayout", "android.widget.TableRow",
            "android.widget.GridLayout", "android.widget.ScrollView", "android.widget.HorizontalScrollView",
            "android.widget.ListView", "android.widget.GridView", "android.widget.ExpandableListView",
            "android.widget.ArrayAdapter", "android.widget.BaseAdapter", "android.widget.SimpleAdapter", "android.widget.ListAdapter",
            "android.widget.Toast", "android.widget.PopupMenu", "android.widget.PopupWindow", "android.widget.SearchView",
            "android.widget.Toolbar", "android.widget.VideoView", "android.widget.MediaController", "android.widget.Chronometer",
            "android.widget.DatePicker", "android.widget.TimePicker", "android.widget.NumberPicker", "android.widget.ViewFlipper", "android.widget.ViewSwitcher",
            // Android SDK - graphics, net, util, text, webkit, database, media, hardware, location
            "android.graphics.Color", "android.graphics.Canvas", "android.graphics.Paint", "android.graphics.Bitmap",
            "android.graphics.BitmapFactory", "android.graphics.Rect", "android.graphics.RectF", "android.graphics.Point", "android.graphics.PointF",
            "android.graphics.Matrix", "android.graphics.Path", "android.graphics.Typeface", "android.graphics.PorterDuff",
            "android.graphics.LinearGradient", "android.graphics.RadialGradient", "android.graphics.Shader",
            "android.graphics.drawable.Drawable", "android.graphics.drawable.BitmapDrawable", "android.graphics.drawable.ColorDrawable",
            "android.graphics.drawable.GradientDrawable", "android.graphics.drawable.StateListDrawable", "android.graphics.drawable.LayerDrawable",
            "android.net.Uri", "android.net.ConnectivityManager", "android.net.Network", "android.net.NetworkCapabilities", "android.net.NetworkRequest",
            "android.util.Log", "android.util.TypedValue", "android.util.DisplayMetrics", "android.util.SparseArray",
            "android.util.SparseBooleanArray", "android.util.SparseIntArray", "android.util.LruCache", "android.util.Pair", "android.util.Size",
            "android.util.Base64", "android.util.JsonReader", "android.util.JsonWriter", "android.util.Xml",
            "android.text.TextUtils", "android.text.Editable", "android.text.TextWatcher", "android.text.InputType",
            "android.text.InputFilter", "android.text.Spannable", "android.text.SpannableString", "android.text.SpannableStringBuilder", "android.text.Html",
            "android.webkit.WebView", "android.webkit.WebViewClient", "android.webkit.WebChromeClient", "android.webkit.WebSettings",
            "android.webkit.WebResourceRequest", "android.webkit.WebResourceResponse", "android.webkit.CookieManager", "android.webkit.ValueCallback",
            "android.database.Cursor", "android.database.MatrixCursor", "android.database.sqlite.SQLiteDatabase",
            "android.database.sqlite.SQLiteOpenHelper", "android.database.sqlite.SQLiteStatement",
            "android.media.MediaPlayer", "android.media.MediaRecorder", "android.media.AudioManager", "android.media.AudioAttributes",
            "android.media.SoundPool", "android.media.RingtoneManager", "android.media.ExifInterface",
            "android.hardware.Sensor", "android.hardware.SensorEvent", "android.hardware.SensorEventListener", "android.hardware.SensorManager",
            "android.location.Location", "android.location.LocationListener", "android.location.LocationManager", "android.location.Geocoder",
            "org.json.JSONObject", "org.json.JSONArray", "org.json.JSONException", "org.json.JSONTokener"
    };

    /**
     * Dynamically probes and builds class completion candidates from the live runtime classpath
     * and the installed Android SDK platform android.jar if present.
     */
    public List<CompletionCandidate> getDiscoverableClassCandidates() {
        List<CompletionCandidate> existing = cachedDiscoverableClasses;
        if (existing != null) {
            return existing;
        }
        Map<String, CompletionCandidate> byFqcn = new LinkedHashMap<>();
        for (String fqcn : DISCOVERABLE_SDK_TYPES) {
            Class<?> clazz = tryLoadClass(fqcn);
            String simpleName;
            String kindLabel;
            if (clazz != null) {
                simpleName = clazz.getSimpleName();
                kindLabel = clazz.isInterface() ? "interface" : (clazz.isEnum() ? "enum" : "class");
                shortNameToFqcnCache.putIfAbsent(simpleName, clazz.getName());
            } else {
                int lastDot = fqcn.lastIndexOf('.');
                simpleName = lastDot > 0 ? fqcn.substring(lastDot + 1) : fqcn;
                kindLabel = "class";
                shortNameToFqcnCache.putIfAbsent(simpleName, fqcn);
            }
            String reqImport = fqcn.startsWith("java.lang.") ? "" : fqcn;
            byFqcn.put(fqcn, new CompletionCandidate(
                    simpleName,
                    simpleName,
                    fqcn,
                    kindLabel,
                    SuggestionKind.CLASS_TYPE,
                    0,
                    104,
                    reqImport
            ));
        }
        List<CompletionCandidate> unmodifiable = Collections.unmodifiableList(new ArrayList<>(byFqcn.values()));
        cachedDiscoverableClasses = unmodifiable;
        return unmodifiable;
    }

    private static String reflectedParameterName(Method method, int index) {
        // getParameters() is not present on all supported Android versions.
        try {
            java.lang.reflect.Parameter parameter = method.getParameters()[index];
            return parameter.isNamePresent() ? parameter.getName() : "";
        } catch (LinkageError | RuntimeException ignored) {
            return "";
        }
    }

    /**
     * Scans the installed Android SDK android.jar (if present in <appFilesDir>/tools/android-sdk/platforms/)
     * once in the background so all 4,000+ standard Android & Java SDK classes are discoverable by name.
     */
    public void indexPlatformAndroidJarIfPresent(java.io.File appFilesDir) {
        if (androidJarIndexed || appFilesDir == null) {
            return;
        }
        java.io.File androidJar = new java.io.File(appFilesDir, "tools/android-sdk/platforms/android-36/android.jar");
        if (!androidJar.isFile()) {
            java.io.File platformsDir = new java.io.File(appFilesDir, "tools/android-sdk/platforms");
            if (platformsDir.isDirectory()) {
                java.io.File[] children = platformsDir.listFiles();
                if (children != null) {
                    for (java.io.File child : children) {
                        java.io.File candidate = new java.io.File(child, "android.jar");
                        if (candidate.isFile()) {
                            androidJar = candidate;
                            break;
                        }
                    }
                }
            }
        }
        if (!androidJar.isFile()) {
            return;
        }
        androidJarIndexed = true;
        List<CompletionCandidate> base = getDiscoverableClassCandidates();
        Map<String, CompletionCandidate> merged = new LinkedHashMap<>(base.size() + 3500);
        for (CompletionCandidate c : base) {
            merged.put(c.getDetailSignature(), c);
        }

        try (java.io.FileInputStream fis = new java.io.FileInputStream(androidJar);
             java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(fis)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !name.endsWith(".class") || name.contains("$")) {
                    continue;
                }
                if (!(name.startsWith("android/")
                        || name.startsWith("java/")
                        || name.startsWith("javax/")
                        || name.startsWith("org/json/")
                        || name.startsWith("org/xml/")
                        || name.startsWith("org/w3c/dom/"))) {
                    continue;
                }
                String fqcn = name.substring(0, name.length() - 6).replace('/', '.');
                if (merged.containsKey(fqcn)) {
                    continue;
                }
                int lastDot = fqcn.lastIndexOf('.');
                if (lastDot <= 0) continue;
                String simpleName = fqcn.substring(lastDot + 1);
                if (simpleName.equals("R") || simpleName.equals("package-info") || simpleName.equals("module-info")) {
                    continue;
                }
                shortNameToFqcnCache.putIfAbsent(simpleName, fqcn);
                String reqImport = fqcn.startsWith("java.lang.") ? "" : fqcn;
                merged.put(fqcn, new CompletionCandidate(
                        simpleName,
                        simpleName,
                        fqcn,
                        "sdk class",
                        SuggestionKind.CLASS_TYPE,
                        0,
                        101,
                        reqImport
                ));
            }
            cachedDiscoverableClasses = Collections.unmodifiableList(new ArrayList<>(merged.values()));
        } catch (Exception ignored) {
        }
    }

    public Class<?> resolveClass(String nameOrFqcn, Map<String, String> fileImports) {
        String fqcn = resolveClassFqcn(nameOrFqcn, fileImports, "");
        if (fqcn.isEmpty()) {
            return null;
        }
        return tryLoadClass(fqcn);
    }

    public List<CompletionCandidate> introspectMembers(
            String nameOrFqcn,
            Map<String, String> fileImports,
            boolean staticOnly
    ) {
        String fqcn = resolveClassFqcn(nameOrFqcn, fileImports, "");
        if (fqcn.isEmpty()) {
            return Collections.emptyList();
        }
        ClassMemberIndex idx = introspectClass(fqcn);
        if (idx == null) {
            return Collections.emptyList();
        }
        return staticOnly ? idx.staticMembers : idx.instanceMembers;
    }

    public static String stripGenericsAndArray(String rawType) {
        if (rawType == null) return "";
        String s = rawType.trim();
        int lt = s.indexOf('<');
        if (lt >= 0) {
            s = s.substring(0, lt).trim();
        }
        while (s.endsWith("[]")) {
            s = s.substring(0, s.length() - 2).trim();
        }
        return s;
    }

    private static String formatTypeSimpleName(Class<?> type) {
        if (type == null) return "void";
        if (type.isArray()) {
            return formatTypeSimpleName(type.getComponentType()) + "[]";
        }
        String simple = type.getSimpleName();
        return simple.isEmpty() ? type.getName() : simple;
    }

    private static int computeMethodPriority(
            Class<?> targetClass,
            Class<?> declaringClass,
            String methodName,
            boolean isObjectMethod
    ) {
        if (isObjectMethod) {
            return 152;
        }
        int score = (declaringClass == targetClass) ? 195 : 186;
        if (methodName.contains("Accessibility")
                || methodName.contains("Autofill")
                || methodName.contains("Handwriting")
                || methodName.contains("ContentCapture")
                || methodName.contains("ScrollCapture")
                || methodName.contains("ReceiveContent")
                || methodName.contains("SystemGesture")
                || methodName.contains("DrawingCache")) {
            score -= 22;
        } else {
            switch (methodName) {
                case "setText":
                case "getText":
                case "setOnClickListener":
                case "setOnLongClickListener":
                case "setVisibility":
                case "getVisibility":
                case "setEnabled":
                case "isEnabled":
                case "setBackgroundColor":
                case "setBackgroundResource":
                case "setTextColor":
                case "setTextSize":
                case "setHint":
                case "setPadding":
                case "setLayoutParams":
                case "findViewById":
                case "setContentView":
                case "getIntent":
                case "startActivity":
                case "finish":
                case "getContext":
                case "getResources":
                case "getString":
                case "addView":
                case "removeView":
                case "removeAllViews":
                case "invalidate":
                case "requestLayout":
                case "post":
                case "length":
                case "isEmpty":
                case "substring":
                case "indexOf":
                case "contains":
                case "replace":
                case "split":
                case "trim":
                case "toLowerCase":
                case "toUpperCase":
                case "startsWith":
                case "endsWith":
                case "format":
                case "valueOf":
                case "add":
                case "get":
                case "set":
                case "remove":
                case "size":
                case "clear":
                case "put":
                case "containsKey":
                case "keySet":
                case "values":
                case "entrySet":
                case "append":
                    score += 12;
                    break;
                default:
                    break;
            }
        }
        return score;
    }

    private static Class<?> tryLoadClass(String fqcn) {
        try {
            ClassLoader cl = RuntimeClassIntrospector.class.getClassLoader();
            return Class.forName(fqcn, false, cl);
        } catch (Throwable t1) {
            try {
                return Class.forName(fqcn);
            } catch (Throwable t2) {
                return null;
            }
        }
    }
}

