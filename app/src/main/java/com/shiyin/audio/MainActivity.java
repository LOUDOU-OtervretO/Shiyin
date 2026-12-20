package com.shiyin.audio;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.imageview.ShapeableImageView;
import com.shiyin.audio.data.Changelog;
import com.shiyin.audio.data.DownloadItem;
import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.download.DownloadService;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.net.UpdateChecker;
import com.shiyin.audio.player.PlaybackController;
import com.shiyin.audio.ui.DownloadAdapter;
import com.shiyin.audio.ui.DownloadDialogs;
import com.shiyin.audio.ui.LiquidNavView;
import com.shiyin.audio.ui.TrackAdapter;
import com.shiyin.audio.util.Formats;
import com.shiyin.audio.util.L10n;
import com.shiyin.audio.util.SearchHistory;
import com.shiyin.audio.util.Settings;
import com.shiyin.audio.util.ShareUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends AppCompatActivity implements TrackAdapter.Listener, DownloadAdapter.Listener {
    private static final String PREFS = Settings.PREFS;
    private static final String[] HOT_KEYWORDS = {
            "周杰伦", "林俊杰", "邓紫棋", "薛之谦", "纯音乐",
            "动漫OST", "粤语经典", "华语说唱", "Lo-Fi", "演唱会Live"
    };

    private static final int REQ_NOTIFICATIONS = 1001;
    private static final int TAB_SEARCH = 0;
    private static final int TAB_DOWNLOADS = 1;
    private static final int TAB_SETTINGS = 2;
    private static final String STATE_TAB = "current_tab";

    private View pageHost;
    private View searchPage;
    private View downloadsPage;
    private View settingsPage;
    private EditText searchInput;
    private View clearBtn;
    private View searchBtn;
    private LinearLayout chipContainer;
    private TextView sectionTitle;
    private TextView sectionSubtitle;
    private RecyclerView trackList;
    private View loadingState;
    private View emptyState;
    private ImageView emptyIcon;
    private TextView emptyTitle;
    private TextView emptySubtitle;
    private TextView emptyAction;
    private View historyPanel;
    private ViewGroup historyChips;
    private View historyClear;
    private TextView downloadSummary;
    private RecyclerView downloadList;
    private View downloadEmpty;
    private TextView downloadEmptyAction;
    private View miniPlayer;
    private ShapeableImageView miniCover;
    private TextView miniTitle;
    private TextView miniAuthor;
    private ImageView miniPlay;
    private ImageView miniNext;
    private LiquidNavView bottomNav;
    private LinearLayout navSearch;
    private TextView navSearchText;
    private ImageView navSearchIcon;
    private LinearLayout navDownloads;
    private TextView navDownloadsText;
    private ImageView navDownloadsIcon;
    private TextView navDownloadBadge;
    private LinearLayout navSettings;
    private TextView navSettingsText;
    private ImageView navSettingsIcon;

    private TextView themeSummary;
    private TextView themeSystem;
    private TextView themeLight;
    private TextView themeDark;
    private TextView saveLocationValue;
    private View resetSaveLocationRow;
    private TextView checkUpdateValue;
    private TextView settingsFooter;
    private TextView langSummary;
    private TextView langCn;
    private TextView langTw;
    private TextView langEn;
    private SwitchCompat bgPlaySwitch;
    private TextView orientAuto;
    private TextView orientLand;
    private TextView orientPort;
    private TextView styleCover;
    private TextView styleVinyl;
    private TextView modeOrder;
    private TextView modeSingle;

    private TrackAdapter trackAdapter;
    private DownloadAdapter downloadAdapter;
    private BiliApi api;
    private PlaybackController playback;
    private DownloadStore store;
    private ActivityResultLauncher<Uri> folderPicker;

    private final List<Track> tracks = new ArrayList<>();
    private String currentQuery = "";
    private int currentPage = 1;
    private int requestSeq = 0;
    private boolean hasMore = false;
    private boolean loadingMore = false;
    private int currentTab = TAB_SEARCH;
    private boolean listenersRegistered = false;
    private String miniCoverUrl = "";
    private boolean checkingUpdate = false;

    private final PlaybackController.Listener playbackListener = new PlaybackController.Listener() {
        @Override
        public void onPlaybackChanged() {
            updatePlaybackUi();
        }

        @Override
        public void onPlaybackError(String message) {
            if (message != null && !message.isEmpty() && !isFinishing()) {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        }
    };

    private final DownloadStore.Listener downloadListener = new DownloadStore.Listener() {
        @Override
        public void onDownloadsChanged() {
            updateNavBadge();
            if (currentTab == TAB_DOWNLOADS) refreshDownloads();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupWindow();
        setContentView(R.layout.activity_main);
        L10n.apply(findViewById(R.id.root));
        bindViews();
        applyNavLabelStyle();
        applyInsets();

        api = BiliApi.get();
        playback = PlaybackController.get();
        store = DownloadStore.get();

        folderPicker = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            Settings.setSaveTree(this, uri.toString(), treeLabel(uri));
            updateSaveLocationUi();
            Toast.makeText(this, L10n.t("保存位置已切换"), Toast.LENGTH_SHORT).show();
        });

        setupRecyclerViews();
        setupSearchBar();
        setupChips();
        setupNavigation();
        setupSettings();
        setupMiniPlayer();

        requestRuntimePermissions();

        if (savedInstanceState != null) {
            int restoredTab = savedInstanceState.getInt(STATE_TAB, TAB_SEARCH);
            if (restoredTab != TAB_SEARCH) switchTab(restoredTab);
        }

        updateNavBadge();
        refreshDownloads();
        updateSaveLocationUi();
        updateThemeUi();
        updateLanguageUi();
        updatePlaybackSettingsUi();

        // 1.0.2: no auto search on launch - show the search history / start page instead.
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().remove(Settings.KEY_LAST_QUERY).apply();
        showIdleState();
    }

    private void setupWindow() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        applyBarAppearance();
    }

    private void applyBarAppearance() {
        boolean night = isNight();
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void bindViews() {
        pageHost = findViewById(R.id.pageHost);
        searchPage = findViewById(R.id.searchPage);
        downloadsPage = findViewById(R.id.downloadsPage);
        settingsPage = findViewById(R.id.settingsPage);
        searchInput = findViewById(R.id.searchInput);
        clearBtn = findViewById(R.id.clearBtn);
        searchBtn = findViewById(R.id.searchBtn);
        chipContainer = findViewById(R.id.chipContainer);
        sectionTitle = findViewById(R.id.sectionTitle);
        sectionSubtitle = findViewById(R.id.sectionSubtitle);
        trackList = findViewById(R.id.trackList);
        loadingState = findViewById(R.id.loadingState);
        emptyState = findViewById(R.id.emptyState);
        emptyIcon = findViewById(R.id.emptyIcon);
        emptyTitle = findViewById(R.id.emptyTitle);
        emptySubtitle = findViewById(R.id.emptySubtitle);
        emptyAction = findViewById(R.id.emptyAction);
        historyPanel = findViewById(R.id.historyPanel);
        historyChips = findViewById(R.id.historyChips);
        historyClear = findViewById(R.id.historyClear);
        downloadSummary = findViewById(R.id.downloadSummary);
        downloadList = findViewById(R.id.downloadList);
        downloadEmpty = findViewById(R.id.downloadEmpty);
        downloadEmptyAction = findViewById(R.id.downloadEmptyAction);
        miniPlayer = findViewById(R.id.miniPlayer);
        miniCover = findViewById(R.id.miniCover);
        miniTitle = findViewById(R.id.miniTitle);
        miniAuthor = findViewById(R.id.miniAuthor);
        miniPlay = findViewById(R.id.miniPlay);
        miniNext = findViewById(R.id.miniNext);
        bottomNav = findViewById(R.id.bottomNav);
        navSearch = findViewById(R.id.navSearch);
        navSearchText = findViewById(R.id.navSearchText);
        navSearchIcon = findViewById(R.id.navSearchIcon);
        navDownloads = findViewById(R.id.navDownloads);
        navDownloadsText = findViewById(R.id.navDownloadsText);
        navDownloadsIcon = findViewById(R.id.navDownloadsIcon);
        navDownloadBadge = findViewById(R.id.navDownloadBadge);
        navSettings = findViewById(R.id.navSettings);
        navSettingsText = findViewById(R.id.navSettingsText);
        navSettingsIcon = findViewById(R.id.navSettingsIcon);

        themeSummary = findViewById(R.id.themeSummary);
        themeSystem = findViewById(R.id.themeSystem);
        themeLight = findViewById(R.id.themeLight);
        themeDark = findViewById(R.id.themeDark);
        saveLocationValue = findViewById(R.id.saveLocationValue);
        resetSaveLocationRow = findViewById(R.id.resetSaveLocationRow);
        checkUpdateValue = findViewById(R.id.checkUpdateValue);
        settingsFooter = findViewById(R.id.settingsFooter);
        langSummary = findViewById(R.id.langSummary);
        langCn = findViewById(R.id.langCn);
        langTw = findViewById(R.id.langTw);
        langEn = findViewById(R.id.langEn);
        bgPlaySwitch = findViewById(R.id.bgPlaySwitch);
        orientAuto = findViewById(R.id.orientAuto);
        orientLand = findViewById(R.id.orientLand);
        orientPort = findViewById(R.id.orientPort);
        styleCover = findViewById(R.id.styleCover);
        styleVinyl = findViewById(R.id.styleVinyl);
        modeOrder = findViewById(R.id.modeOrder);
        modeSingle = findViewById(R.id.modeSingle);
    }

    /** English tab labels are longer ("Downloads"); shrink them a little so each 1.5:1 cell fits. */
    private void applyNavLabelStyle() {
        boolean en = L10n.lang() == L10n.LANG_EN;
        TextView[] labels = {navSearchText, navDownloadsText, navSettingsText};
        for (TextView tv : labels) {
            tv.setTextSize(en ? 10.5f : 13f);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tv.getLayoutParams();
            lp.setMarginStart(dp(en ? 4 : 7));
            tv.setLayoutParams(lp);
        }
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            pageHost.setPadding(0, bars.top, 0, 0);

            // 1.0.5: the nav view carries 16dp of its own transparent outer padding for the
            // shader's contact shadow, so only the system bar inset is added here.
            ViewGroup.MarginLayoutParams navLp = (ViewGroup.MarginLayoutParams) bottomNav.getLayoutParams();
            navLp.bottomMargin = bars.bottom;
            bottomNav.setLayoutParams(navLp);

            ViewGroup.MarginLayoutParams miniLp = (ViewGroup.MarginLayoutParams) miniPlayer.getLayoutParams();
            miniLp.bottomMargin = dp(86) + bars.bottom;
            miniPlayer.setLayoutParams(miniLp);
            return insets;
        });
    }

    private void requestRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, DownloadDialogs.REQ_STORAGE);
        }
    }

    private void setupRecyclerViews() {
        trackAdapter = new TrackAdapter(this);
        trackList.setLayoutManager(new LinearLayoutManager(this));
        trackList.setAdapter(trackAdapter);
        trackList.setItemAnimator(null);
        trackList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) prefetchVisibleTracks();
                if (dy <= 0 || loadingMore || !hasMore) return;
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm == null) return;
                int lastVisible = lm.findLastVisibleItemPosition();
                if (lastVisible >= tracks.size() - 4) loadMore();
            }
        });

        downloadAdapter = new DownloadAdapter(this);
        downloadList.setLayoutManager(new LinearLayoutManager(this));
        downloadList.setAdapter(downloadAdapter);
        downloadList.setItemAnimator(null);
    }

    private void setupSearchBar() {
        searchBtn.setOnClickListener(v -> doSearchFromInput());
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                doSearchFromInput();
                return true;
            }
            return false;
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearBtn.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        clearBtn.setOnClickListener(v -> {
            searchInput.setText("");
            showIdleState();
        });
        historyClear.setOnClickListener(v -> {
            SearchHistory.clear(this);
            renderHistory();
            if (currentQuery.isEmpty()) showIdleState();
        });
    }

    private void setupChips() {
        chipContainer.removeAllViews();
        for (String keyword : HOT_KEYWORDS) {
            final String label = L10n.t(keyword);
            TextView chip = makeChip(label, false);
            chip.setOnClickListener(v -> {
                searchInput.setText(label);
                searchInput.setSelection(label.length());
                performSearch(label, false);
            });
            chipContainer.addView(chip);
        }
    }

    private TextView makeChip(String text, boolean history) {
        TextView chip = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        lp.rightMargin = dp(8);
        lp.bottomMargin = dp(8);
        lp.gravity = Gravity.CENTER_VERTICAL;
        chip.setLayoutParams(lp);
        chip.setBackgroundResource(history ? R.drawable.bg_chip_history : R.drawable.bg_chip);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setText(text);
        chip.setTextColor(ContextCompat.getColor(this, history ? R.color.accent_text : R.color.chip_text));
        chip.setTextSize(13);
        chip.setSingleLine(true);
        chip.setClickable(true);
        chip.setFocusable(true);
        return chip;
    }

    /** Rebuilds the history chips. Hidden entirely when there is no history yet. */
    private void renderHistory() {
        historyChips.removeAllViews();
        List<String> items = SearchHistory.list(this);
        if (items.isEmpty()) {
            historyPanel.setVisibility(View.GONE);
            return;
        }
        historyPanel.setVisibility(View.VISIBLE);
        for (final String kw : items) {
            TextView chip = makeChip(kw, true);
            chip.setOnClickListener(v -> {
                searchInput.setText(kw);
                searchInput.setSelection(kw.length());
                performSearch(kw, false);
            });
            chip.setOnLongClickListener(v -> {
                SearchHistory.remove(this, kw);
                renderHistory();
                Toast.makeText(this, L10n.fmt("已从历史中移除「%s」", kw), Toast.LENGTH_SHORT).show();
                return true;
            });
            historyChips.addView(chip);
        }
    }

    private void setupNavigation() {
        bottomNav.setOnTabSelectedListener(index -> {
            int tab = Math.max(TAB_SEARCH, Math.min(TAB_SETTINGS, index));
            if (tab != currentTab) applyTab(tab);
        });
        downloadEmptyAction.setOnClickListener(v -> switchTab(TAB_SEARCH));
        applyTab(TAB_SEARCH);
    }

    private void setupMiniPlayer() {
        miniPlayer.setOnClickListener(v -> {
            if (playback.current() != null) {
                startActivity(new Intent(this, PlayerActivity.class));
            }
        });
        miniPlay.setOnClickListener(v -> playback.toggle());
        miniNext.setOnClickListener(v -> {
            if (playback.canNext()) playback.next();
        });
    }

    private void switchTab(int tab) {
        bottomNav.setSelectedTab(tab, true);
        applyTab(tab);
    }

    private void applyTab(int tab) {
        currentTab = tab;
        searchPage.setVisibility(tab == TAB_SEARCH ? View.VISIBLE : View.GONE);
        downloadsPage.setVisibility(tab == TAB_DOWNLOADS ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);

        LiquidNavView.styleTab(navSearch, navSearchIcon, navSearchText, tab == TAB_SEARCH);
        LiquidNavView.styleTab(navDownloads, navDownloadsIcon, navDownloadsText, tab == TAB_DOWNLOADS);
        LiquidNavView.styleTab(navSettings, navSettingsIcon, navSettingsText, tab == TAB_SETTINGS);

        if (tab != TAB_SEARCH) hideKeyboard();
        if (tab == TAB_DOWNLOADS) {
            refreshDownloads();
            updateNavBadge();
        }
        if (tab == TAB_SETTINGS) {
            updateSaveLocationUi();
            updateThemeUi();
            updateLanguageUi();
            updatePlaybackSettingsUi();
        }
    }

    // ---------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------

    private void setupSettings() {
        themeSystem.setOnClickListener(v -> selectTheme(Settings.THEME_SYSTEM));
        themeLight.setOnClickListener(v -> selectTheme(Settings.THEME_LIGHT));
        themeDark.setOnClickListener(v -> selectTheme(Settings.THEME_DARK));

        findViewById(R.id.saveLocationRow).setOnClickListener(v -> openFolderPicker());
        resetSaveLocationRow.setOnClickListener(v -> {
            Settings.clearSaveTree(this);
            updateSaveLocationUi();
            Toast.makeText(this, L10n.t("已恢复默认保存位置"), Toast.LENGTH_SHORT).show();
        });

        langCn.setOnClickListener(v -> selectLanguage(L10n.LANG_ZH_CN));
        langTw.setOnClickListener(v -> selectLanguage(L10n.LANG_ZH_TW));
        langEn.setOnClickListener(v -> selectLanguage(L10n.LANG_EN));

        bgPlaySwitch.setChecked(Settings.backgroundPlay(this));
        bgPlaySwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Settings.setBackgroundPlay(this, isChecked);
            updatePlaybackSettingsUi();
        });
        orientAuto.setOnClickListener(v -> selectOrientation(Settings.ORIENT_AUTO));
        orientLand.setOnClickListener(v -> selectOrientation(Settings.ORIENT_LANDSCAPE));
        orientPort.setOnClickListener(v -> selectOrientation(Settings.ORIENT_PORTRAIT));
        styleCover.setOnClickListener(v -> selectPlayerStyle(Settings.STYLE_COVER));
        styleVinyl.setOnClickListener(v -> selectPlayerStyle(Settings.STYLE_VINYL));
        modeOrder.setOnClickListener(v -> selectPlayMode(Settings.PLAY_ORDER));
        modeSingle.setOnClickListener(v -> selectPlayMode(Settings.PLAY_SINGLE));

        checkUpdateValue.setText(L10n.fmt("当前版本 %s", BuildConfig.VERSION_NAME));
        findViewById(R.id.checkUpdateRow).setOnClickListener(v -> checkForUpdates());
        findViewById(R.id.changelogRow).setOnClickListener(v -> showChangelog());
        findViewById(R.id.githubRow).setOnClickListener(v -> openUrl(UpdateChecker.REPO_URL));
        findViewById(R.id.licenseRow).setOnClickListener(v -> showLicense());

        settingsFooter.setText(L10n.fmt("阿布音乐库 %s（%d）· 音频来自 B 站公开接口\n请仅用于个人学习与有权保存的内容备份",
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));

        View changelogSummary = findViewById(R.id.changelogSummary);
        if (changelogSummary instanceof TextView) {
            ((TextView) changelogSummary).setText(Changelog.latestSummary());
        }
    }

    private void selectTheme(int mode) {
        if (Settings.themeMode(this) == mode) {
            updateThemeUi();
            return;
        }
        Settings.setThemeMode(this, mode);
        Settings.applyTheme(mode);
    }

    private void updateThemeUi() {
        int mode = Settings.themeMode(this);
        String label = mode == Settings.THEME_LIGHT ? L10n.t("浅色（Liquid Glass 亮色）")
                : mode == Settings.THEME_DARK ? L10n.t("深色") : L10n.t("跟随系统");
        themeSummary.setText(label);
        styleThemeChip(themeSystem, mode == Settings.THEME_SYSTEM);
        styleThemeChip(themeLight, mode == Settings.THEME_LIGHT);
        styleThemeChip(themeDark, mode == Settings.THEME_DARK);
    }

    private void styleThemeChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_nav_active : 0);
        chip.setTextColor(ContextCompat.getColor(this,
                selected ? R.color.accent : R.color.text_secondary));
    }

    private void selectLanguage(int lang) {
        if (Settings.language(this) == lang) {
            updateLanguageUi();
            return;
        }
        L10n.setLanguage(this, lang);
        Toast.makeText(this, L10n.t("显示语言已切换"), Toast.LENGTH_SHORT).show();
        recreate();
    }

    private void updateLanguageUi() {
        int lang = Settings.language(this);
        langSummary.setText(lang == L10n.LANG_EN ? "English"
                : lang == L10n.LANG_ZH_TW ? "繁體中文" : "简体中文");
        styleThemeChip(langCn, lang == L10n.LANG_ZH_CN);
        styleThemeChip(langTw, lang == L10n.LANG_ZH_TW);
        styleThemeChip(langEn, lang == L10n.LANG_EN);
    }

    private void selectOrientation(int mode) {
        Settings.setPlayerOrientation(this, mode);
        updatePlaybackSettingsUi();
    }

    private void selectPlayerStyle(int style) {
        Settings.setPlayerStyle(this, style);
        updatePlaybackSettingsUi();
    }

    private void selectPlayMode(int mode) {
        Settings.setPlayMode(this, mode);
        playback.notifyModeChanged();
        updatePlaybackSettingsUi();
    }

    private void updatePlaybackSettingsUi() {
        boolean bg = Settings.backgroundPlay(this);
        if (bgPlaySwitch.isChecked() != bg) bgPlaySwitch.setChecked(bg);
        bgPlaySwitch.setContentDescription(L10n.t(bg ? "后台播放已开启" : "后台播放已关闭"));
        bgPlaySwitch.setAlpha(1f);
        int orient = Settings.playerOrientation(this);
        styleThemeChip(orientAuto, orient == Settings.ORIENT_AUTO);
        styleThemeChip(orientLand, orient == Settings.ORIENT_LANDSCAPE);
        styleThemeChip(orientPort, orient == Settings.ORIENT_PORTRAIT);
        int style = Settings.playerStyle(this);
        styleThemeChip(styleCover, style == Settings.STYLE_COVER);
        styleThemeChip(styleVinyl, style == Settings.STYLE_VINYL);
        int mode = Settings.playMode(this);
        styleThemeChip(modeOrder, mode == Settings.PLAY_ORDER);
        styleThemeChip(modeSingle, mode == Settings.PLAY_SINGLE);
    }

    private void openFolderPicker() {
        try {
            folderPicker.launch(null);
        } catch (Exception e) {
            Toast.makeText(this, L10n.fmt("无法打开文件夹选择器：%s", e.getMessage()), Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSaveLocationUi() {
        String label = Settings.saveTreeLabel(this);
        String uri = Settings.saveTree(this);
        if (uri == null) {
            saveLocationValue.setText(L10n.t(Settings.DEFAULT_FOLDER_LABEL));
            resetSaveLocationRow.setVisibility(View.GONE);
        } else {
            saveLocationValue.setText(label);
            resetSaveLocationRow.setVisibility(View.VISIBLE);
        }
    }

    private String treeLabel(Uri uri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(uri);
            if (docId != null && docId.contains(":")) {
                String path = docId.substring(docId.indexOf(':') + 1);
                if (path.isEmpty()) return L10n.t("存储根目录");
                return L10n.fmt("自选文件夹 · %s", path);
            }
            return L10n.fmt("自选文件夹 · %s", docId);
        } catch (Exception e) {
            return L10n.t("自选文件夹");
        }
    }

    private void checkForUpdates() {
        if (checkingUpdate) return;
        checkingUpdate = true;
        checkUpdateValue.setText(L10n.t("正在检测…"));
        UpdateChecker.check((result, error) -> {
            checkingUpdate = false;
            if (isFinishing() || isDestroyed()) return;
            checkUpdateValue.setText(L10n.fmt("当前版本 %s", BuildConfig.VERSION_NAME));
            if (error != null && result == null) {
                new AlertDialog.Builder(this)
                        .setTitle(L10n.t("检测失败"))
                        .setMessage(L10n.fmt("%s\n\n可以到 GitHub 项目主页手动查看最新版本。", error))
                        .setNegativeButton(L10n.t("关闭"), null)
                        .setPositiveButton(L10n.t("打开发布页"), (d, w) -> openUrl(UpdateChecker.REPO_URL + "/releases"))
                        .show();
                return;
            }
            if (result == null) return;
            if (!result.hasUpdate) {
                new AlertDialog.Builder(this)
                        .setTitle(L10n.t("已是最新版本"))
                        .setMessage(L10n.fmt("当前 %s 已经是最新版本。", BuildConfig.VERSION_NAME))
                        .setPositiveButton(L10n.t("好"), null)
                        .show();
                return;
            }
            String notes = result.notes == null || result.notes.trim().isEmpty()
                    ? L10n.t("（该版本没有填写更新说明）") : result.notes.trim();
            new AlertDialog.Builder(this)
                    .setTitle(L10n.fmt("发现新版本 %s", result.latestVersion))
                    .setMessage(notes)
                    .setNegativeButton(L10n.t("稍后"), null)
                    .setPositiveButton(result.apkUrl != null ? L10n.t("下载新版") : L10n.t("打开发布页"), (d, w) ->
                            openUrl(result.apkUrl != null ? result.apkUrl : result.pageUrl))
                    .show();
        });
    }

    private void showChangelog() {
        new AlertDialog.Builder(this)
                .setTitle(L10n.t("更新日志"))
                .setMessage(Changelog.render())
                .setPositiveButton(L10n.t("知道了"), null)
                .show();
    }

    private void showLicense() {
        new AlertDialog.Builder(this)
                .setTitle(L10n.t("开源许可与免责声明"))
                .setMessage(L10n.t("阿布音乐库（Abu Music，原名拾音 BiliAudio）由开源作者 LOUDOU-OtervretO 开发，以 MIT 协议开源，与哔哩哔哩官方无任何关联。\n\n"
                        + "本应用仅解析 B 站公开接口返回的音频流，不登录、不破解、不绕过任何付费或加密机制。"
                        + "下载内容请仅用于个人学习与有权保存的备份，请勿二次上传、传播或商用。\n\n"
                        + "第三方组件：\n"
                        + "· AndroidX / Media3 / Material Components / OkHttp — Apache-2.0\n"
                        + "· Glide — BSD-3-Clause + Apache-2.0\n"
                        + "· FFmpegKit（ffmpeg-kit-audio）— LGPL-3.0，内含 FFmpeg。"
                        + "相关库以独立动态库形式打包，可自行替换；源码见项目 THIRD_PARTY_NOTICES.md。"))
                .setPositiveButton(L10n.t("好"), null)
                .show();
    }

    private void openUrl(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, L10n.t("没有可用的浏览器"), Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------

    /** Start page: no search performed, history chips (if any) or a short hint are shown. */
    private void showIdleState() {
        currentQuery = "";
        requestSeq++;
        hasMore = false;
        loadingMore = false;
        tracks.clear();
        trackAdapter.setItems(tracks);
        loadingState.setVisibility(View.GONE);
        emptyState.setVisibility(View.GONE);
        trackList.setVisibility(View.INVISIBLE);
        trackList.scrollToPosition(0);

        sectionTitle.setText(L10n.t("发现音乐"));
        List<String> history = SearchHistory.list(this);
        if (history.isEmpty()) {
            historyPanel.setVisibility(View.GONE);
            sectionSubtitle.setText(L10n.t("搜索你喜欢的歌曲、歌手或 UP 主"));
            showEmpty(L10n.t("搜点什么好呢"),
                    L10n.t("输入歌曲或歌手名，从 B 站找到喜欢的声音\n也可以点上面的热门词试试"),
                    null, null);
            emptyState.setVisibility(View.VISIBLE);
        } else {
            sectionSubtitle.setText(L10n.t("输入关键词搜索，或从下方历史记录继续"));
            renderHistory();
        }
    }

    private void doSearchFromInput() {
        String q = searchInput.getText() == null ? "" : searchInput.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, L10n.t("先输入歌曲、歌手或 UP 主名字"), Toast.LENGTH_SHORT).show();
            searchInput.requestFocus();
            showKeyboard(searchInput);
            return;
        }
        performSearch(q, false);
    }

    private void performSearch(String keyword, boolean append) {
        if (keyword == null) return;
        final String kw = keyword.trim();
        if (kw.isEmpty()) return;

        if (!append) {
            currentQuery = kw;
            currentPage = 1;
            requestSeq++;
            hasMore = false;
            loadingMore = false;
            tracks.clear();
            trackAdapter.setItems(tracks);
            hideEmpty();
            historyPanel.setVisibility(View.GONE);
            loadingState.setVisibility(View.VISIBLE);
            trackList.setVisibility(View.INVISIBLE);
            sectionTitle.setText("「" + kw + "」");
            sectionSubtitle.setText(L10n.t("正在搜索并联想相关歌曲…"));
            SearchHistory.add(this, kw);
            hideKeyboard();
            api.searchAsync(kw, 1, searchCallback(kw, requestSeq, 1, false));
        } else {
            if (loadingMore || !hasMore) return;
            loadingMore = true;
            trackAdapter.setFooterState(TrackAdapter.FOOTER_LOADING);
            int nextPage = currentPage + 1;
            api.searchAsync(kw, nextPage, searchCallback(kw, requestSeq, nextPage, true));
        }
    }

    /** Turns ["进击的巨人 主题曲", "进击的巨人 歌曲"] into "主题曲 / 歌曲" for the subtitle. */
    private static String expansionLabel(List<String> terms, String kw) {
        if (terms == null || terms.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String term : terms) {
            if (term == null) continue;
            String label = term;
            if (kw != null && term.startsWith(kw)) label = term.substring(kw.length()).trim();
            if (label.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" / ");
            sb.append(label);
        }
        return sb.toString();
    }

    private BiliApi.Callback<BiliApi.SearchResult> searchCallback(
            final String kw, final int seq, final int page, final boolean append) {
        return new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                if (isFinishing() || seq != requestSeq || !kw.equals(currentQuery)) return;
                loadingMore = false;
                loadingState.setVisibility(View.GONE);

                if (append) {
                    currentPage = page;
                    boolean added = false;
                    if (result.tracks != null && !result.tracks.isEmpty()) {
                        Set<String> existing = new HashSet<>();
                        for (Track item : tracks) {
                            if (item != null && item.bvid != null) existing.add(item.bvid);
                        }
                        for (Track item : result.tracks) {
                            if (item != null && item.bvid != null && existing.add(item.bvid)) {
                                tracks.add(item);
                                added = true;
                            }
                        }
                    }
                    trackAdapter.setItems(tracks);
                    hasMore = result.hasMore && added;
                    trackAdapter.setFooterState(hasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    sectionSubtitle.setText(L10n.fmt("已加载 %d 首歌曲 · 点歌曲行即可播放", tracks.size()));
                } else {
                    tracks.clear();
                    if (result.tracks != null) tracks.addAll(result.tracks);
                    hasMore = result.hasMore && !tracks.isEmpty();
                    trackAdapter.setItems(tracks);
                    trackAdapter.setFooterState(hasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    sectionTitle.setText("「" + kw + "」");
                    if (tracks.isEmpty()) {
                        sectionSubtitle.setText(L10n.t("没有找到像歌曲的结果"));
                        showEmpty(L10n.t("没有找到像歌曲的结果"),
                                L10n.t("已过滤讲解、实况、教程等非音乐视频\n换个关键词试试，比如「歌手 + 歌名」\n例如：周杰伦 晴天"),
                                L10n.t("换个关键词"), v -> {
                                    searchInput.requestFocus();
                                    showKeyboard(searchInput);
                                });
                    } else {
                        hideEmpty();
                        trackList.setVisibility(View.VISIBLE);
                        String expansion = expansionLabel(result.expandedTerms, kw);
                        if (!expansion.isEmpty()) {
                            sectionSubtitle.setText(L10n.fmt("已筛出 %d 首歌曲 · 已联想「%s」",
                                    tracks.size(), expansion));
                        } else {
                            sectionSubtitle.setText(L10n.fmt("已筛出 %d 首歌曲 · 点歌曲行即可播放", tracks.size()));
                        }
                        trackList.scrollToPosition(0);
                    }
                }
                prefetchVisibleTracks();
                updatePlaybackUi();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || seq != requestSeq || !kw.equals(currentQuery)) return;
                loadingMore = false;
                loadingState.setVisibility(View.GONE);
                String msg = message == null || message.isEmpty() ? L10n.t("请检查网络后重试") : message;
                if (append) {
                    hasMore = false;
                    trackAdapter.setFooterState(TrackAdapter.FOOTER_END);
                    Toast.makeText(MainActivity.this, L10n.fmt("加载更多失败：%s", msg), Toast.LENGTH_SHORT).show();
                } else {
                    tracks.clear();
                    trackAdapter.setItems(tracks);
                    sectionTitle.setText("「" + kw + "」");
                    sectionSubtitle.setText(L10n.t("搜索失败"));
                    showEmpty(L10n.t("搜索失败"), L10n.fmt("%s\n检查网络后再试一次", msg), L10n.t("重新搜索"),
                            v -> performSearch(kw, false));
                }
            }
        };
    }

    /**
     * 1.0.2: pre-fetch video detail (pages / collection) for the rows near the viewport so a tap
     * only needs a single play-url request. Duplicate requests are ignored by BiliApi.
     */
    private void prefetchVisibleTracks() {
        if (api == null || trackAdapter == null || tracks.isEmpty()) return;
        RecyclerView.LayoutManager lm = trackList.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) return;
        LinearLayoutManager linear = (LinearLayoutManager) lm;
        int first = Math.max(0, linear.findFirstVisibleItemPosition());
        int last = Math.min(tracks.size() - 1, linear.findLastVisibleItemPosition() + 8);
        for (int i = first; i <= last; i++) {
            final Track t = tracks.get(i);
            if (t == null || t.pageCount > 0 || t.isLocal()) continue;
            final int index = i;
            api.prefetchAsync(t, () -> {
                if (isFinishing() || index >= tracks.size()) return;
                trackAdapter.notifyItemChanged(index);
            });
        }
    }

    private void loadMore() {
        if (loadingMore || !hasMore || currentQuery.isEmpty()) return;
        performSearch(currentQuery, true);
    }

    private void showEmpty(String title, String subtitle, String actionText, View.OnClickListener action) {
        emptyTitle.setText(title);
        emptySubtitle.setText(subtitle);
        if (actionText == null || action == null) {
            emptyAction.setVisibility(View.GONE);
        } else {
            emptyAction.setVisibility(View.VISIBLE);
            emptyAction.setText(actionText);
            emptyAction.setOnClickListener(action);
        }
        if (emptyIcon != null && (title.contains("失败") || title.contains("失敗")
                || title.toLowerCase(java.util.Locale.ROOT).contains("fail") || title.contains("エラー"))) {
            emptyIcon.setImageResource(R.drawable.ic_refresh);
        } else if (emptyIcon != null) {
            emptyIcon.setImageResource(R.drawable.ic_headphones);
        }
        emptyState.setVisibility(View.VISIBLE);
        trackList.setVisibility(View.INVISIBLE);
    }

    private void hideEmpty() {
        emptyState.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------------
    // Track interactions
    // ---------------------------------------------------------------------

    @Override
    public void onTrackClick(int position) {
        if (position < 0 || position >= tracks.size()) return;
        hideKeyboard();
        playback.playQueue(new ArrayList<>(tracks), position);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    public void onTrackDownload(int position) {
        if (position < 0 || position >= tracks.size()) return;
        DownloadDialogs.show(this, tracks.get(position));
    }

    // ---------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------

    private void refreshDownloads() {
        if (store == null || downloadAdapter == null) return;
        List<DownloadItem> active = store.getActive();
        List<DownloadItem> completed = store.getCompleted();
        Track cur = playback.current();
        String localUri = cur != null && cur.isLocal() ? cur.localUri : "";
        downloadAdapter.submit(active, completed, localUri, playback.isPlaying());

        boolean empty = active.isEmpty() && completed.isEmpty();
        downloadList.setVisibility(empty ? View.GONE : View.VISIBLE);
        downloadEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);

        long totalBytes = 0L;
        for (DownloadItem d : completed) totalBytes += Math.max(0L, d.sizeBytes);
        int running = 0;
        for (DownloadItem d : active) if (d.isRunning()) running++;
        StringBuilder sb = new StringBuilder();
        sb.append(L10n.fmt("%d 首歌曲 · %s", completed.size(), Formats.bytes(totalBytes)));
        if (running > 0) sb.append(L10n.fmt(" · %d 个下载中", running));
        downloadSummary.setText(sb.toString());
    }

    private void updateNavBadge() {
        if (store == null || navDownloadBadge == null) return;
        int running = 0;
        for (DownloadItem d : store.getActive()) if (d.isRunning()) running++;
        if (running <= 0) {
            navDownloadBadge.setVisibility(View.GONE);
        } else {
            navDownloadBadge.setVisibility(View.VISIBLE);
            navDownloadBadge.setText(running > 99 ? "99+" : String.valueOf(running));
        }
    }

    @Override
    public void onCompletedClick(DownloadItem item) {
        List<DownloadItem> done = store.getCompleted();
        List<Track> queue = new ArrayList<>();
        int start = -1;
        for (int i = 0; i < done.size(); i++) {
            DownloadItem d = done.get(i);
            Track t = d.toTrack();
            t.localUri = d.localUri;
            t.localFormat = d.format;
            queue.add(t);
            if (d.id.equals(item.id)) start = i;
        }
        if (start < 0) return;
        hideKeyboard();
        playback.playQueue(queue, start);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    public void onShare(DownloadItem item) {
        ShareUtils.shareAudio(this, item.localUri, item.displayTitle());
    }

    @Override
    public void onDelete(DownloadItem item) {
        new AlertDialog.Builder(this)
                .setTitle(L10n.t("删除下载"))
                .setMessage(L10n.fmt("将删除《%s》并同时移除已保存的音频文件，确定继续吗？", item.displayTitle()))
                .setNegativeButton(L10n.t("取消"), null)
                .setPositiveButton(L10n.t("删除"), (dialog, which) -> {
                    Track cur = playback.current();
                    if (cur != null && cur.isLocal() && item.localUri.equals(cur.localUri) && playback.isPlaying()) {
                        playback.toggle();
                    }
                    store.removeCompleted(item.id);
                    Toast.makeText(this, L10n.t("已删除"), Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    @Override
    public void onRemoveActive(DownloadItem item) {
        if (item.isFailed()) {
            store.removeActive(item.id);
        } else {
            DownloadService.cancel(this, item.id);
        }
    }

    // ---------------------------------------------------------------------
    // Playback UI
    // ---------------------------------------------------------------------

    private void updatePlaybackUi() {
        if (trackAdapter == null || miniPlayer == null) return;
        Track cur = playback.current();
        boolean playing = playback.isPlaying();
        trackAdapter.setPlayback(cur != null && !cur.isLocal() ? cur.cacheKey() : "", playing);

        if (cur == null) {
            miniPlayer.setVisibility(View.GONE);
            refreshDownloads();
            return;
        }
        miniPlayer.setVisibility(View.VISIBLE);
        miniTitle.setText(cur.displayTitle());
        String sub = cur.author == null ? "" : cur.author;
        if (cur.isLocal()) sub = sub.isEmpty() ? L10n.t("本地音频") : L10n.fmt("%s · 本地音频", sub);
        miniAuthor.setText(sub);
        miniPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        miniNext.setAlpha(playback.canNext() ? 1f : 0.35f);

        String cover = cur.cover == null ? "" : cur.cover;
        if (!cover.equals(miniCoverUrl)) {
            miniCoverUrl = cover;
            if (cover.isEmpty()) {
                miniCover.setImageResource(R.drawable.bg_cover_placeholder);
            } else {
                Glide.with(this).load(cover)
                        .placeholder(R.drawable.bg_cover_placeholder)
                        .error(R.drawable.bg_cover_placeholder)
                        .centerCrop()
                        .transition(DrawableTransitionOptions.withCrossFade(180))
                        .into(miniCover);
            }
        }
        refreshDownloads();
    }

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, currentTab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!listenersRegistered) {
            playback.addListener(playbackListener);
            store.addListener(downloadListener);
            listenersRegistered = true;
        }
        updatePlaybackUi();
        updateNavBadge();
        if (currentTab == TAB_DOWNLOADS) refreshDownloads();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (listenersRegistered) {
            playback.removeListener(playbackListener);
            store.removeListener(downloadListener);
            listenersRegistered = false;
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showKeyboard(EditText editText) {
        editText.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (focus != null && imm != null) {
            imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }
    }
}