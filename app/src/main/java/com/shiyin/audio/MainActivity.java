package com.shiyin.audio;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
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
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.imageview.ShapeableImageView;
import com.shiyin.audio.data.Changelog;
import com.shiyin.audio.data.DownloadItem;
import com.shiyin.audio.data.DownloadStore;
import com.shiyin.audio.data.MusicCollection;
import com.shiyin.audio.data.Track;
import com.shiyin.audio.download.DownloadService;
import com.shiyin.audio.net.BiliApi;
import com.shiyin.audio.net.UpdateChecker;
import com.shiyin.audio.player.PlaybackController;
import com.shiyin.audio.ui.CollectionAdapter;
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
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity implements TrackAdapter.Listener, DownloadAdapter.Listener {
    private static final String PREFS = Settings.PREFS;
    private static final String[] HOT_KEYWORDS = {
            "周杰伦", "林俊杰", "邓紫棋", "薛之谦", "纯音乐",
            "动漫OST", "粤语经典", "华语说唱", "Lo-Fi", "演唱会Live"
    };

    /** 1.0.8: channels on the "单曲" tab. Index 0 uses Bilibili's music ranking; the rest search. */
    private static final String[] SINGLE_CHANNEL_LABELS = {
            "B站热歌", "华语流行", "动漫OST", "纯音乐", "粤语经典",
            "英文流行", "古风", "说唱", "摇滚"
    };
    private static final String[] SINGLE_CHANNEL_QUERIES = {
            "", "华语流行 无损 单曲", "动漫OST 主题曲", "纯音乐 治愈 钢琴", "粤语经典 无损",
            "英文歌 无损", "国风 无损 单曲", "中文说唱 歌曲", "摇滚 乐队 现场"
    };
    private static final int RANKING_BATCH_SIZE = 12;

    private static final int REQ_NOTIFICATIONS = 1001;
    /** 1.0.8: Recommend / Singles / Collections / Downloads / Settings. */
    private static final int TAB_RECOMMEND = 0;
    private static final int TAB_SINGLES = 1;
    private static final int TAB_COLLECTIONS = 2;
    private static final int TAB_DOWNLOADS = 3;
    private static final int TAB_SETTINGS = 4;
    private static final String STATE_TAB = "current_tab";
    private static final int TAB_COUNT = 5;

    private static final int SEARCH_WRAP_HEIGHT_DP = 66;

    private View pageHost;
    /** 1.0.8: the former search page is now the "Singles" page with an expandable search bar. */
    private View searchPage;
    private View singlesPage;
    private View recommendSearchToggle;
    private ImageView recommendSearchToggleIcon;
    private View recommendSearchWrap;
    private EditText recommendSearchInput;
    private View recommendClearBtn;
    private View recommendSearchGo;
    private View singlesSearchToggle;
    private ImageView singlesSearchToggleIcon;
    private View singlesSearchWrap;
    private View collectionsSearchToggle;
    private ImageView collectionsSearchToggleIcon;
    private View collectionsSearchWrap;
    private EditText collectionsSearchInput;
    private View collectionsClearBtn;
    private View collectionsSearchGo;
    private View collectionsPage;
    private TextView collectionsHeading;
    private TextView collectionsSubheading;
    private View collectionsHome;
    private View collectionDetail;
    private View downloadsPage;
    private View settingsPage;
    private EditText searchInput;
    private View clearBtn;
    private View searchBtn;
    private View hotChipsScroll;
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

    private LinearLayout singlesChipContainer;
    private RecyclerView singlesList;
    private View singlesLoadingView;
    private View singlesEmptyView;
    private TextView singlesEmptyTitle;
    private TextView singlesEmptySubtitle;
    private TextView singlesEmptyAction;
    private TextView singlesSectionTitle;
    private TextView singlesSectionSubtitle;
    private TextView singlesPlayAll;
    private TextView singlesRefresh;
    private TextView singlesHeroCount;

    private RecyclerView collectionGrid;
    private RecyclerView collectionTrackList;
    private FrameLayout collectionDetailArt;
    private TextView collectionDetailHeading;
    private TextView collectionDetailSubheading;
    private TextView collectionDetailSymbol;
    private TextView collectionDetailTag;
    private TextView collectionDetailTitle;
    private TextView collectionDetailDesc;
    private TextView collectionDetailPlayAll;
    private TextView collectionDetailCount;
    private View collectionDetailBack;
    private View collectionLoadingView;
    private View collectionEmptyView;
    private TextView collectionEmptyTitle;
    private TextView collectionEmptySubtitle;
    private TextView collectionEmptyAction;

    private TextView downloadSummary;
    private RecyclerView downloadList;
    private View downloadEmpty;
    private TextView downloadEmptyAction;
    private EditText downloadLinkInput;
    private View downloadLinkPasteBtn;
    private View downloadLinkResolveBtn;
    private TextView downloadLinkError;
    private View downloadLinkProgressRow;
    private TextView downloadLinkProgressText;
    private boolean linkResolving = false;
    private View miniPlayer;
    private ShapeableImageView miniCover;
    private TextView miniTitle;
    private TextView miniAuthor;
    private ImageView miniPlay;
    private ImageView miniNext;
    private LiquidNavView bottomNav;
    private ViewGroup navRecommend;
    private ImageView navRecommendIcon;
    private TextView navRecommendText;
    private ViewGroup navSingles;
    private TextView navSinglesText;
    private ImageView navSinglesIcon;
    private ViewGroup navCollections;
    private TextView navCollectionsText;
    private ImageView navCollectionsIcon;
    private ViewGroup navDownloads;
    private TextView navDownloadsText;
    private ImageView navDownloadsIcon;
    private TextView navDownloadBadge;
    private ViewGroup navSettings;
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
    private TrackAdapter singlesAdapter;
    private TrackAdapter collectionTrackAdapter;
    private CollectionAdapter collectionGridAdapter;
    private DownloadAdapter downloadAdapter;
    private BiliApi api;
    private PlaybackController playback;
    private DownloadStore store;
    private ActivityResultLauncher<Uri> folderPicker;

    private final List<Track> tracks = new ArrayList<>();
    private String currentQuery = "";
    private String searchSubtitle = "";
    private String searchErrorMsg = "";
    private boolean searchLoading = false;
    private boolean searchError = false;
    private boolean recommendSearchExpanded = false;
    private boolean singlesSearchExpanded = false;
    private boolean collectionsSearchExpanded = false;
    private int currentPage = 1;
    private int requestSeq = 0;
    private boolean hasMore = false;
    private boolean loadingMore = false;
    private int currentTab = TAB_RECOMMEND;
    private boolean navApplied = false;
    private Boolean lastMiniPlaying = null;
    private boolean listenersRegistered = false;
    private String miniCoverUrl = "";
    private boolean checkingUpdate = false;

    // Singles recommendations state
    private final List<Track> singlesTracks = new ArrayList<>();
    private final List<Track> singlesRanking = new ArrayList<>();
    private int singlesChannel = 0;
    private int singlesPageIndex = 1;
    private int singlesNumPages = 1;
    private int singlesReqSeq = 0;
    private int rankingBatch = 0;
    private boolean singlesLoading = false;
    private boolean singlesLoadingMore = false;
    private boolean singlesHasMore = false;
    private boolean singlesLoaded = false;
    private boolean rankingLoaded = false;

    // Collections state
    private final List<MusicCollection> collections = MusicCollection.all();
    private final List<MusicCollection> searchCollections = new ArrayList<>();
    private CollectionAdapter searchCollectionAdapter;
    private boolean showingSearchCollections = false;
    private final List<Track> collectionTracks = new ArrayList<>();
    private MusicCollection currentCollection;
    private int collectionReqSeq = 0;
    private int collectionPage = 1;
    private int collectionNumPages = 1;
    private boolean collectionLoading = false;
    private boolean collectionLoadingMore = false;
    private boolean collectionHasMore = false;
    private boolean collectionDetailVisible = false;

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
        setupSingles();
        setupCollections();
        setupNavigation();
        setupSettings();
        setupMiniPlayer();

        requestRuntimePermissions();

        if (savedInstanceState != null) {
            int restoredTab = savedInstanceState.getInt(STATE_TAB, TAB_RECOMMEND);
            restoredTab = Math.max(TAB_RECOMMEND, Math.min(TAB_SETTINGS, restoredTab));
            if (restoredTab != TAB_RECOMMEND) switchTab(restoredTab);
        }

        updateNavBadge();
        refreshDownloads();
        updateSaveLocationUi();
        updateThemeUi();
        updateLanguageUi();
        updatePlaybackSettingsUi();

        // 1.0.8: no auto search on launch - Recommend opens first; search expands on demand.
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().remove(Settings.KEY_LAST_QUERY).apply();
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
        singlesPage = findViewById(R.id.singlesPage);
        recommendSearchToggle = findViewById(R.id.recommendSearchToggle);
        recommendSearchToggleIcon = findViewById(R.id.recommendSearchToggleIcon);
        recommendSearchWrap = findViewById(R.id.recommendSearchWrap);
        recommendSearchInput = findViewById(R.id.recommendSearchInput);
        recommendClearBtn = findViewById(R.id.recommendClearBtn);
        recommendSearchGo = findViewById(R.id.recommendSearchGo);
        singlesSearchToggle = findViewById(R.id.singlesSearchToggle);
        singlesSearchToggleIcon = findViewById(R.id.singlesSearchToggleIcon);
        singlesSearchWrap = findViewById(R.id.singlesSearchWrap);
        collectionsSearchToggle = findViewById(R.id.collectionsSearchToggle);
        collectionsSearchToggleIcon = findViewById(R.id.collectionsSearchToggleIcon);
        collectionsSearchWrap = findViewById(R.id.collectionsSearchWrap);
        collectionsSearchInput = findViewById(R.id.collectionsSearchInput);
        collectionsClearBtn = findViewById(R.id.collectionsClearBtn);
        collectionsSearchGo = findViewById(R.id.collectionsSearchGo);
        collectionsPage = findViewById(R.id.collectionsPage);
        collectionsHeading = findViewById(R.id.collectionsHeading);
        collectionsSubheading = findViewById(R.id.collectionsSubheading);
        collectionsHome = findViewById(R.id.collectionsHome);
        collectionDetail = findViewById(R.id.collectionDetail);
        downloadsPage = findViewById(R.id.downloadsPage);
        settingsPage = findViewById(R.id.settingsPage);
        searchInput = findViewById(R.id.searchInput);
        clearBtn = findViewById(R.id.clearBtn);
        searchBtn = findViewById(R.id.searchBtn);
        hotChipsScroll = findViewById(R.id.hotChipsScroll);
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

        singlesChipContainer = findViewById(R.id.singlesChipContainer);
        singlesList = findViewById(R.id.singlesList);
        singlesLoadingView = findViewById(R.id.singlesLoading);
        singlesEmptyView = findViewById(R.id.singlesEmpty);
        singlesEmptyTitle = findViewById(R.id.singlesEmptyTitle);
        singlesEmptySubtitle = findViewById(R.id.singlesEmptySubtitle);
        singlesEmptyAction = findViewById(R.id.singlesEmptyAction);
        singlesSectionTitle = findViewById(R.id.singlesSectionTitle);
        singlesSectionSubtitle = findViewById(R.id.singlesSectionSubtitle);
        singlesPlayAll = findViewById(R.id.singlesPlayAll);
        singlesRefresh = findViewById(R.id.singlesRefresh);
        singlesHeroCount = findViewById(R.id.singlesHeroCount);

        collectionGrid = findViewById(R.id.collectionGrid);
        collectionTrackList = findViewById(R.id.collectionTrackList);
        collectionDetailArt = findViewById(R.id.collectionDetailArt);
        collectionDetailHeading = findViewById(R.id.collectionDetailHeading);
        collectionDetailSubheading = findViewById(R.id.collectionDetailSubheading);
        collectionDetailSymbol = findViewById(R.id.collectionDetailSymbol);
        collectionDetailTag = findViewById(R.id.collectionDetailTag);
        collectionDetailTitle = findViewById(R.id.collectionDetailTitle);
        collectionDetailDesc = findViewById(R.id.collectionDetailDesc);
        collectionDetailPlayAll = findViewById(R.id.collectionDetailPlayAll);
        collectionDetailCount = findViewById(R.id.collectionDetailCount);
        collectionDetailBack = findViewById(R.id.collectionDetailBack);
        collectionLoadingView = findViewById(R.id.collectionLoading);
        collectionEmptyView = findViewById(R.id.collectionEmpty);
        collectionEmptyTitle = findViewById(R.id.collectionEmptyTitle);
        collectionEmptySubtitle = findViewById(R.id.collectionEmptySubtitle);
        collectionEmptyAction = findViewById(R.id.collectionEmptyAction);

        downloadSummary = findViewById(R.id.downloadSummary);
        downloadList = findViewById(R.id.downloadList);
        downloadEmpty = findViewById(R.id.downloadEmpty);
        downloadEmptyAction = findViewById(R.id.downloadEmptyAction);
        downloadLinkInput = findViewById(R.id.downloadLinkInput);
        downloadLinkPasteBtn = findViewById(R.id.downloadLinkPasteBtn);
        downloadLinkResolveBtn = findViewById(R.id.downloadLinkResolveBtn);
        downloadLinkError = findViewById(R.id.downloadLinkError);
        downloadLinkProgressRow = findViewById(R.id.downloadLinkProgressRow);
        downloadLinkProgressText = findViewById(R.id.downloadLinkProgressText);
        miniPlayer = findViewById(R.id.miniPlayer);
        miniCover = findViewById(R.id.miniCover);
        miniTitle = findViewById(R.id.miniTitle);
        miniAuthor = findViewById(R.id.miniAuthor);
        miniPlay = findViewById(R.id.miniPlay);
        miniNext = findViewById(R.id.miniNext);
        bottomNav = findViewById(R.id.bottomNav);
        navRecommend = findViewById(R.id.navRecommend);
        navRecommendIcon = findViewById(R.id.navRecommendIcon);
        navRecommendText = findViewById(R.id.navRecommendText);
        navSingles = findViewById(R.id.navSingles);
        navSinglesText = findViewById(R.id.navSinglesText);
        navSinglesIcon = findViewById(R.id.navSinglesIcon);
        navCollections = findViewById(R.id.navCollections);
        navCollectionsText = findViewById(R.id.navCollectionsText);
        navCollectionsIcon = findViewById(R.id.navCollectionsIcon);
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

    /** 1.0.8: five labeled tabs share the capsule width, so English labels stay compact. */
        /** 1.1.0.1: vertical icon-above-label tabs (iOS 26 / Coolapk style), compact and font-safe. */
    private void applyNavLabelStyle() {
        int lang = L10n.lang();
        boolean en = lang == L10n.LANG_EN;
        boolean tw = lang == L10n.LANG_ZH_TW;
        if (en) {
            navRecommendText.setText("Picks");
            navSinglesText.setText("Songs");
            navCollectionsText.setText("Sets");
            navDownloadsText.setText("Saved");
            navSettingsText.setText("Settings");
        } else if (tw) {
            navRecommendText.setText("推薦");
            navSinglesText.setText("單曲");
            navCollectionsText.setText("合集");
            navDownloadsText.setText("下載");
            navSettingsText.setText("設定");
        } else {
            navRecommendText.setText("推荐");
            navSinglesText.setText("单曲");
            navCollectionsText.setText("合集");
            navDownloadsText.setText("下载");
            navSettingsText.setText("设置");
        }
        TextView[] labels = {navRecommendText, navSinglesText, navCollectionsText, navDownloadsText, navSettingsText};
        for (TextView tv : labels) {
            tv.setTextSize(en ? 9.8f : 10.8f);
            tv.setIncludeFontPadding(false);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tv.getLayoutParams();
            lp.setMarginStart(0);
            lp.setMarginEnd(0);
            lp.topMargin = dp(2);
            tv.setLayoutParams(lp);
        }
        int iconSize = dp(en ? 20 : 22);
        setNavIconSize(navRecommendIcon, iconSize);
        setNavIconSize(navSinglesIcon, iconSize);
        setNavIconSize(navCollectionsIcon, iconSize);
        setNavIconSize(navDownloadsIcon, iconSize);
        setNavIconSize(navSettingsIcon, iconSize);
    }

    private void setNavIconSize(ImageView icon, int sizePx) {
        if (icon == null) return;
        ViewGroup.LayoutParams lp = icon.getLayoutParams();
        lp.width = sizePx;
        lp.height = sizePx;
        icon.setLayoutParams(lp);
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
            miniLp.bottomMargin = dp(92) + bars.bottom;
            miniPlayer.setLayoutParams(miniLp);
            bottomNav.setTranslationY(0f);
            miniPlayer.setTranslationY(0f);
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
        // Search results
        trackAdapter = new TrackAdapter(this);
        trackList.setLayoutManager(new LinearLayoutManager(this));
        trackList.setAdapter(trackAdapter);
        trackList.setItemAnimator(null);
        trackList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) prefetchVisibleTracks(trackAdapter, trackList, tracks);
                if (dy <= 0 || loadingMore || !hasMore) return;
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm == null) return;
                int lastVisible = lm.findLastVisibleItemPosition();
                if (lastVisible >= tracks.size() - 4) loadMore();
            }
        });

        // Singles recommendations
        singlesAdapter = new TrackAdapter(new TrackAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                playTrackList(singlesTracks, position);
            }

            @Override
            public void onTrackDownload(int position) {
                if (position >= 0 && position < singlesTracks.size()) {
                    DownloadDialogs.show(MainActivity.this, singlesTracks.get(position));
                }
            }
        });
        singlesList.setLayoutManager(new LinearLayoutManager(this));
        singlesList.setAdapter(singlesAdapter);
        singlesList.setItemAnimator(null);
        singlesList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) prefetchVisibleTracks(singlesAdapter, singlesList, singlesTracks);
                if (dy <= 0 || singlesLoadingMore || !singlesHasMore || singlesChannel == 0) return;
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm == null) return;
                if (lm.findLastVisibleItemPosition() >= singlesTracks.size() - 4) {
                    loadSinglesPage(singlesPageIndex + 1, true, false);
                }
            }
        });

        // Collection grid + detail list
        collectionGridAdapter = new CollectionAdapter(collections, this::openCollection);
        collectionGrid.setLayoutManager(new GridLayoutManager(this, 2));
        collectionGrid.setAdapter(collectionGridAdapter);
        collectionGrid.setItemAnimator(null);

        collectionTrackAdapter = new TrackAdapter(new TrackAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                playTrackList(collectionTracks, position);
            }

            @Override
            public void onTrackDownload(int position) {
                if (position >= 0 && position < collectionTracks.size()) {
                    DownloadDialogs.show(MainActivity.this, collectionTracks.get(position));
                }
            }
        });
        collectionTrackList.setLayoutManager(new LinearLayoutManager(this));
        collectionTrackList.setAdapter(collectionTrackAdapter);
        collectionTrackList.setItemAnimator(null);
        collectionTrackList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) prefetchVisibleTracks(collectionTrackAdapter, collectionTrackList, collectionTracks);
                if (dy <= 0 || collectionLoadingMore || !collectionHasMore) return;
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm == null) return;
                if (lm.findLastVisibleItemPosition() >= collectionTracks.size() - 4) {
                    loadCollectionPage(collectionPage + 1, true);
                }
            }
        });

        downloadAdapter = new DownloadAdapter(this);
        downloadList.setLayoutManager(new LinearLayoutManager(this));
        downloadList.setAdapter(downloadAdapter);
        downloadList.setItemAnimator(null);
    }

    // ---------------------------------------------------------------------
    // Singles recommendations (1.0.8)
    // ---------------------------------------------------------------------

    private void setupSingles() {
        singlesPlayAll.setOnClickListener(v -> {
            if (singlesTracks.isEmpty()) {
                Toast.makeText(this, L10n.t("还没有可播放的推荐歌曲"), Toast.LENGTH_SHORT).show();
            } else {
                playTrackList(singlesTracks, 0);
            }
        });
        singlesRefresh.setOnClickListener(v -> refreshSingles());
        singlesEmptyAction.setOnClickListener(v -> retrySingles());
        buildSinglesChips();
    }

    private void buildSinglesChips() {
        singlesChipContainer.removeAllViews();
        for (int i = 0; i < SINGLE_CHANNEL_LABELS.length; i++) {
            final int index = i;
            String label = L10n.t(SINGLE_CHANNEL_LABELS[i]);
            TextView chip = makeChip(label, false);
            boolean active = index == singlesChannel;
            if (active) {
                chip.setBackgroundResource(R.drawable.bg_nav_active);
                chip.setTextColor(ContextCompat.getColor(this, R.color.accent_text));
            }
            chip.setOnClickListener(v -> {
                if (index == singlesChannel) return;
                singlesChannel = index;
                singlesPageIndex = 1;
                singlesHasMore = false;
                singlesLoaded = false;
                singlesTracks.clear();
                singlesAdapter.setItems(singlesTracks);
                buildSinglesChips();
                if (index == 0) loadRankingSingles(); else loadSinglesPage(1, false, true);
            });
            singlesChipContainer.addView(chip);
        }
    }

    private void refreshSingles() {
        if (singlesLoading) return;
        int ch = singlesChannel;
        if (ch == 0) {
            if (!rankingLoaded || singlesRanking.isEmpty()) {
                loadRankingSingles();
            } else {
                int batches = Math.max(1, (singlesRanking.size() + RANKING_BATCH_SIZE - 1) / RANKING_BATCH_SIZE);
                rankingBatch = (rankingBatch + 1) % batches;
                applyRankingBatch();
            }
            return;
        }
        int nextPage = singlesPageIndex + 1;
        if (nextPage > Math.max(1, singlesNumPages)) nextPage = 1;
        loadSinglesPage(nextPage, false, false);
    }

    private void retrySingles() {
        if (singlesLoading) return;
        if (singlesChannel == 0) {
            loadRankingSingles();
        } else {
            loadSinglesPage(Math.max(1, singlesPageIndex), false, false);
        }
    }

    private void loadRankingSingles() {
        final int seq = ++singlesReqSeq;
        singlesLoading = true;
        showSinglesLoading();
        singlesSectionTitle.setText(L10n.t(SINGLE_CHANNEL_LABELS[0]));
        singlesSectionSubtitle.setText(L10n.t("正在读取 B 站音乐区实时热度…"));
        singlesHeroCount.setText("—");
        api.rankingAsync(new BiliApi.Callback<List<Track>>() {
            @Override
            public void onSuccess(List<Track> result) {
                if (isFinishing() || seq != singlesReqSeq || singlesChannel != 0) return;
                singlesLoading = false;
                singlesRanking.clear();
                if (result != null) singlesRanking.addAll(result);
                rankingLoaded = true;
                rankingBatch = 0;
                if (singlesRanking.isEmpty()) {
                    singlesLoaded = false;
                    showSinglesEmpty(L10n.t("暂时没有推荐"),
                            L10n.t("B 站热歌榜里暂时没有筛出歌曲\n可以换个分类，或稍后点重新加载"),
                            true);
                    return;
                }
                applyRankingBatch();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || seq != singlesReqSeq || singlesChannel != 0) return;
                singlesLoading = false;
                rankingLoaded = false;
                String msg = message == null || message.isEmpty() ? L10n.t("请检查网络后重试") : message;
                singlesSectionSubtitle.setText(L10n.t("推荐加载失败"));
                showSinglesEmpty(L10n.t("推荐加载失败"),
                        L10n.fmt("%s\n检查网络后再试一次", msg), true);
            }
        });
    }

    private void applyRankingBatch() {
        singlesTracks.clear();
        int size = singlesRanking.size();
        if (size > 0) {
            int start = (rankingBatch * RANKING_BATCH_SIZE) % size;
            int count = Math.min(RANKING_BATCH_SIZE, size);
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < count; i++) {
                Track t = singlesRanking.get((start + i) % size);
                if (t != null && t.bvid != null && seen.add(t.bvid)) singlesTracks.add(t);
            }
        }
        singlesLoaded = true;
        singlesPageIndex = 1;
        singlesNumPages = 0;
        singlesHasMore = false;
        hideSinglesStates();
        singlesAdapter.setItems(singlesTracks);
        singlesAdapter.setFooterState(TrackAdapter.FOOTER_END);
        singlesList.setVisibility(View.VISIBLE);
        singlesList.scrollToPosition(0);
        singlesSectionTitle.setText(L10n.t(SINGLE_CHANNEL_LABELS[0]));
        singlesSectionSubtitle.setText(L10n.fmt("B 站音乐区热度精选 · 共 %d 首", singlesTracks.size()));
        singlesHeroCount.setText(L10n.fmt("%d 首", singlesTracks.size()));
        if (singlesTracks.isEmpty()) {
            showSinglesEmpty(L10n.t("暂时没有推荐"),
                    L10n.t("B 站热歌榜里暂时没有筛出歌曲\n可以换个分类，或稍后点重新加载"), true);
        } else {
            prefetchVisibleTracks(singlesAdapter, singlesList, singlesTracks);
        }
        // If the user is already on the Singles tab, fill its idle "popular singles" list too.
        if (currentTab == TAB_SINGLES && currentQuery.isEmpty()) {
            showIdleState();
        }
        updatePlaybackUi();
    }

    private void loadSinglesPage(final int page, final boolean append, final boolean channelChanged) {
        if (singlesChannel == 0) {
            loadRankingSingles();
            return;
        }
        if (append) {
            if (singlesLoading || singlesLoadingMore || !singlesHasMore) return;
            singlesLoadingMore = true;
            singlesAdapter.setFooterState(TrackAdapter.FOOTER_LOADING);
        } else {
            if (singlesLoading) return;
            singlesLoading = true;
            if (channelChanged || singlesTracks.isEmpty()) {
                showSinglesLoading();
            } else {
                // Keep the old batch visible while "换一批" is fetching the next page.
                singlesLoadingState(true);
            }
        }
        final int ch = singlesChannel;
        final String query = SINGLE_CHANNEL_QUERIES[ch];
        final int seq = ++singlesReqSeq;
        api.searchRecommendationAsync(query, Math.max(1, page), new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                if (isFinishing() || seq != singlesReqSeq || ch != singlesChannel) return;
                singlesLoading = false;
                singlesLoadingMore = false;
                hideSinglesStates();
                if (append) {
                    singlesPageIndex = page;
                    boolean added = false;
                    Set<String> existing = new HashSet<>();
                    for (Track item : singlesTracks) {
                        if (item != null && item.bvid != null) existing.add(item.bvid);
                    }
                    if (result != null && result.tracks != null) {
                        for (Track item : result.tracks) {
                            if (item != null && item.bvid != null && existing.add(item.bvid)) {
                                singlesTracks.add(item);
                                added = true;
                            }
                        }
                    }
                    singlesHasMore = result != null && result.hasMore && added;
                    singlesAdapter.setItems(singlesTracks);
                    singlesAdapter.setFooterState(singlesHasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    updateSinglesHeader();
                } else {
                    singlesTracks.clear();
                    if (result != null && result.tracks != null) singlesTracks.addAll(result.tracks);
                    singlesNumPages = result == null ? 1 : Math.max(1, result.numPages);
                    singlesPageIndex = page;
                    if (singlesTracks.isEmpty() && page > 1) {
                        // Wrapped page was empty: go back to the first page once.
                        singlesPageIndex = 1;
                        singlesLoading = false;
                        loadSinglesPage(1, false, false);
                        return;
                    }
                    singlesLoaded = true;
                    singlesHasMore = result != null && result.hasMore && !singlesTracks.isEmpty();
                    hideSinglesStates();
                    singlesAdapter.setItems(singlesTracks);
                    singlesAdapter.setFooterState(singlesHasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    singlesList.setVisibility(View.VISIBLE);
                    singlesList.scrollToPosition(0);
                    if (singlesTracks.isEmpty()) {
                        String label = L10n.t(SINGLE_CHANNEL_LABELS[ch]);
                        singlesSectionTitle.setText(label);
                        singlesSectionSubtitle.setText(L10n.t("这个分类暂时没有筛出歌曲"));
                        singlesHeroCount.setText("0 首");
                        showSinglesEmpty(L10n.t("暂时没有推荐"),
                                L10n.t("这个分类暂时没有筛出像歌曲的结果\n换一个分类试试，或稍后重新加载"), true);
                    } else {
                        updateSinglesHeader();
                    }
                }
                if (!singlesTracks.isEmpty()) {
                    prefetchVisibleTracks(singlesAdapter, singlesList, singlesTracks);
                }
                updatePlaybackUi();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || seq != singlesReqSeq || ch != singlesChannel) return;
                singlesLoading = false;
                singlesLoadingMore = false;
                String msg = message == null || message.isEmpty() ? L10n.t("请检查网络后重试") : message;
                if (append) {
                    singlesHasMore = false;
                    singlesAdapter.setFooterState(TrackAdapter.FOOTER_END);
                    Toast.makeText(MainActivity.this, L10n.fmt("加载更多失败：%s", msg), Toast.LENGTH_SHORT).show();
                } else {
                    singlesSectionTitle.setText(L10n.t(SINGLE_CHANNEL_LABELS[ch]));
                    singlesSectionSubtitle.setText(L10n.t("推荐加载失败"));
                    singlesHeroCount.setText("—");
                    showSinglesEmpty(L10n.t("推荐加载失败"),
                            L10n.fmt("%s\n检查网络后再试一次", msg), true);
                }
            }
        });
    }

    private void updateSinglesHeader() {
        int ch = Math.max(0, Math.min(singlesChannel, SINGLE_CHANNEL_LABELS.length - 1));
        singlesSectionTitle.setText(L10n.t(SINGLE_CHANNEL_LABELS[ch]));
        singlesSectionSubtitle.setText(L10n.fmt("已筛出 %d 首歌曲 · 点歌曲行即可播放", singlesTracks.size()));
        singlesHeroCount.setText(L10n.fmt("%d 首", singlesTracks.size()));
    }

    private void showSinglesLoading() {
        singlesLoadingView.setVisibility(View.VISIBLE);
        singlesEmptyView.setVisibility(View.GONE);
        singlesList.setVisibility(View.INVISIBLE);
    }

    private void singlesLoadingState(boolean show) {
        if (show) {
            singlesLoadingView.setVisibility(View.VISIBLE);
            singlesEmptyView.setVisibility(View.GONE);
        } else {
            singlesLoadingView.setVisibility(View.GONE);
        }
    }

    private void hideSinglesStates() {
        singlesLoadingView.setVisibility(View.GONE);
        singlesEmptyView.setVisibility(View.GONE);
    }

    private void showSinglesEmpty(String title, String subtitle, boolean retry) {
        singlesLoadingView.setVisibility(View.GONE);
        singlesList.setVisibility(View.INVISIBLE);
        singlesEmptyTitle.setText(title);
        singlesEmptySubtitle.setText(subtitle);
        singlesEmptyAction.setVisibility(retry ? View.VISIBLE : View.GONE);
        singlesEmptyAction.setText(L10n.t("重新加载"));
        singlesEmptyView.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------------
    // Curated collections (1.0.8)
    // ---------------------------------------------------------------------

    private void setupCollections() {
        collectionDetailBack.setOnClickListener(v -> showCollectionsHome());
        collectionDetailPlayAll.setOnClickListener(v -> {
            if (collectionTracks.isEmpty()) {
                Toast.makeText(this, L10n.t("这个合集还没有可播放的歌曲"), Toast.LENGTH_SHORT).show();
            } else {
                playTrackList(collectionTracks, 0);
            }
        });
        collectionEmptyAction.setOnClickListener(v -> loadCollectionPage(Math.max(1, collectionPage), false));
        searchCollectionAdapter = new CollectionAdapter(searchCollections, this::openCollection);
        collectionsHome.setVisibility(View.VISIBLE);
        collectionDetail.setVisibility(View.GONE);
        refreshCollectionsView();
    }

    /**
     * 1.0.8: the Collections tab shows the curated grid normally, or — when a search query is
     * active — the collections matching that query, so the bottom navigation can flip between
     * "单曲" results and "合集" results without searching again.
     */
    private void refreshCollectionsView() {
        boolean hasQuery = !currentQuery.isEmpty();
        showingSearchCollections = hasQuery;
        if (hasQuery) {
            rebuildSearchCollections(currentQuery);
            collectionGrid.setAdapter(searchCollectionAdapter);
            collectionsHeading.setText("「" + currentQuery + "」" + L10n.t("合集"));
            collectionsSubheading.setText(L10n.fmt("找到 %d 个相关合集 · 点开即可连续播放", searchCollections.size()));
            String current = collectionsSearchInput.getText() == null ? "" : collectionsSearchInput.getText().toString();
            if (!currentQuery.equals(current)) {
                collectionsSearchInput.setText(currentQuery);
                collectionsSearchInput.setSelection(currentQuery.length());
            }
        } else {
            collectionGrid.setAdapter(collectionGridAdapter);
            collectionsHeading.setText(L10n.t("精选合集"));
            collectionsSubheading.setText(L10n.t("知名歌手、分类歌单、B站连播合集，点开就能听"));
        }
        collectionGrid.scrollToPosition(0);
    }

    /** Builds "合集" results for the active keyword: one query-bound playlist + matching curated ones. */
    private void rebuildSearchCollections(String kw) {
        searchCollections.clear();
        if (kw != null && !kw.isEmpty()) {
            searchCollections.add(MusicCollection.forSearch(kw));
            String q = kw.toLowerCase(Locale.ROOT);
            for (MusicCollection c : collections) {
                String hay = (c.title + " " + c.tag + " " + c.subtitle + " " + c.query + " " + c.symbol)
                        .toLowerCase(Locale.ROOT);
                if (hay.contains(q)) searchCollections.add(c);
            }
        }
        if (searchCollectionAdapter != null) searchCollectionAdapter.notifyDataSetChanged();
    }

    /** Hides collection detail and returns to the grid (search results when a query is active). */
    private void closeCollectionDetail() {
        collectionDetailVisible = false;
        collectionReqSeq++;
        collectionLoading = false;
        collectionLoadingMore = false;
        collectionDetail.animate().cancel();
        collectionDetail.setAlpha(1f);
        collectionDetail.setTranslationY(0f);
        collectionDetail.setVisibility(View.GONE);
        collectionsHome.setVisibility(View.VISIBLE);
        collectionsHome.setAlpha(0f);
        collectionsHome.setTranslationY(dp(8));
        collectionsHome.animate().alpha(1f).translationY(0f).setDuration(200)
                .setInterpolator(new DecelerateInterpolator(1.5f)).start();
    }

    private void openCollection(int position) {
        List<MusicCollection> list = showingSearchCollections ? searchCollections : collections;
        if (position < 0 || position >= list.size()) return;
        currentCollection = list.get(position);
        collectionDetailVisible = true;
        collectionsHome.animate().cancel();
        collectionsHome.setVisibility(View.GONE);
        collectionDetail.animate().cancel();
        collectionDetail.setAlpha(0f);
        collectionDetail.setTranslationY(dp(14));
        collectionDetail.setVisibility(View.VISIBLE);
        collectionDetail.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(new DecelerateInterpolator(1.7f)).start();

        float density = getResources().getDisplayMetrics().density;
        collectionDetailArt.setBackground(CollectionAdapter.artworkBackground(currentCollection, 18f * density));
        collectionDetailSymbol.setText(L10n.t(currentCollection.symbol));
        collectionDetailTag.setText(L10n.t(currentCollection.tag));
        collectionDetailTitle.setText(L10n.t(currentCollection.title));
        collectionDetailDesc.setText(L10n.t(currentCollection.subtitle));
        collectionDetailHeading.setText(currentCollection.compilation
                ? L10n.t("连播合集") : L10n.t(currentCollection.tag) + L10n.t("合集"));
        collectionDetailSubheading.setText(L10n.t("来自 B 站音乐 · 正在整理"));
        collectionDetailCount.setText("");

        collectionTracks.clear();
        collectionTrackAdapter.setItems(collectionTracks);
        collectionHasMore = false;
        collectionPage = 1;
        collectionNumPages = 1;
        loadCollectionPage(1, false);
    }

    private void showCollectionsHome() {
        closeCollectionDetail();
    }

    private void loadCollectionPage(final int page, final boolean append) {
        if (currentCollection == null) return;
        if (append) {
            if (collectionLoading || collectionLoadingMore || !collectionHasMore) return;
            collectionLoadingMore = true;
            collectionTrackAdapter.setFooterState(TrackAdapter.FOOTER_LOADING);
        } else {
            if (collectionLoading) return;
            collectionLoading = true;
            collectionLoadingView.setVisibility(View.VISIBLE);
            collectionEmptyView.setVisibility(View.GONE);
            collectionTrackList.setVisibility(View.INVISIBLE);
        }
        final MusicCollection def = currentCollection;
        final int seq = ++collectionReqSeq;
        BiliApi.Callback<BiliApi.SearchResult> callback = new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                if (isFinishing() || seq != collectionReqSeq || def != currentCollection
                        || !collectionDetailVisible) return;
                collectionLoading = false;
                collectionLoadingMore = false;
                collectionLoadingView.setVisibility(View.GONE);
                collectionEmptyView.setVisibility(View.GONE);
                if (append) {
                    collectionPage = page;
                    boolean added = false;
                    Set<String> existing = new HashSet<>();
                    for (Track item : collectionTracks) {
                        if (item != null && item.bvid != null) existing.add(item.bvid);
                    }
                    if (result != null && result.tracks != null) {
                        for (Track item : result.tracks) {
                            if (item != null && item.bvid != null && existing.add(item.bvid)) {
                                collectionTracks.add(item);
                                added = true;
                            }
                        }
                    }
                    collectionHasMore = result != null && result.hasMore && added;
                    collectionTrackAdapter.setItems(collectionTracks);
                    collectionTrackAdapter.setFooterState(collectionHasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    updateCollectionHeader(def);
                } else {
                    collectionTracks.clear();
                    if (result != null && result.tracks != null) collectionTracks.addAll(result.tracks);
                    collectionNumPages = result == null ? 1 : Math.max(1, result.numPages);
                    collectionPage = page;
                    if (collectionTracks.isEmpty() && page > 1) {
                        collectionPage = 1;
                        collectionLoading = false;
                        loadCollectionPage(1, false);
                        return;
                    }
                    collectionHasMore = result != null && result.hasMore && !collectionTracks.isEmpty();
                    collectionTrackAdapter.setItems(collectionTracks);
                    collectionTrackAdapter.setFooterState(collectionHasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    if (collectionTracks.isEmpty()) {
                        showCollectionEmpty(L10n.t("合集暂时没有歌曲"),
                                L10n.t("这个类型暂时没有筛出像歌曲的结果\n换一个合集试试，或稍后重新加载"));
                        updateCollectionHeader(def);
                    } else {
                        collectionTrackList.setVisibility(View.VISIBLE);
                        collectionTrackList.scrollToPosition(0);
                        updateCollectionHeader(def);
                    }
                }
                if (!collectionTracks.isEmpty()) {
                    prefetchVisibleTracks(collectionTrackAdapter, collectionTrackList, collectionTracks);
                }
                updatePlaybackUi();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || seq != collectionReqSeq || def != currentCollection
                        || !collectionDetailVisible) return;
                collectionLoading = false;
                collectionLoadingMore = false;
                collectionLoadingView.setVisibility(View.GONE);
                String msg = message == null || message.isEmpty() ? L10n.t("请检查网络后重试") : message;
                if (append) {
                    collectionHasMore = false;
                    collectionTrackAdapter.setFooterState(TrackAdapter.FOOTER_END);
                    Toast.makeText(MainActivity.this, L10n.fmt("加载更多失败：%s", msg), Toast.LENGTH_SHORT).show();
                } else {
                    collectionDetailSubheading.setText(L10n.t("合集加载失败"));
                    showCollectionEmpty(L10n.t("合集加载失败"),
                            L10n.fmt("%s\n检查网络后再试一次", msg));
                }
            }
        };
        if (def.compilation) {
            api.searchCompilationsAsync(def.query, Math.max(1, page), callback);
        } else {
            api.searchRecommendationAsync(def.query, Math.max(1, page), callback);
        }
    }

    private void updateCollectionHeader(MusicCollection def) {
        int n = collectionTracks.size();
        collectionDetailHeading.setText(def.compilation
                ? L10n.t("连播合集") : L10n.t(def.tag) + L10n.t("合集"));
        if (def.compilation) {
            collectionDetailSubheading.setText(L10n.fmt("%s · 共 %d 个连播合集", L10n.t(def.title), n));
            collectionDetailCount.setText(L10n.fmt("%d 个视频 · 每个视频连播多首歌曲", n));
        } else {
            collectionDetailSubheading.setText(L10n.fmt("%s · 共 %d 首歌曲", L10n.t(def.title), n));
            collectionDetailCount.setText(L10n.fmt("%d 首歌曲 · 筛选自 B 站", n));
        }
    }

    private void showCollectionEmpty(String title, String subtitle) {
        collectionTrackList.setVisibility(View.INVISIBLE);
        collectionEmptyTitle.setText(title);
        collectionEmptySubtitle.setText(subtitle);
        collectionEmptyAction.setText(L10n.t("重新加载"));
        collectionEmptyView.setVisibility(View.VISIBLE);
    }

    private void setupSearchBar() {
        // The same collapsing pill lives on Recommend, Singles and Collections. Submitting from
        // Recommend or Collections always lands on Singles, where results can be flipped between
        // "单曲" and "合集".
        attachClearWatcher(recommendSearchInput, recommendClearBtn);
        attachClearWatcher(collectionsSearchInput, collectionsClearBtn);
        recommendSearchGo.setOnClickListener(v -> submitRecommendSearch());
        recommendSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                submitRecommendSearch();
                return true;
            }
            return false;
        });
        recommendClearBtn.setOnClickListener(v -> {
            recommendSearchInput.setText("");
            recommendSearchInput.requestFocus();
        });
        recommendSearchToggle.setOnClickListener(v -> toggleRecommendSearch());

        collectionsSearchGo.setOnClickListener(v -> submitCollectionsSearch());
        collectionsSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                submitCollectionsSearch();
                return true;
            }
            return false;
        });
        collectionsClearBtn.setOnClickListener(v -> {
            boolean hadQuery = !currentQuery.isEmpty();
            collectionsSearchInput.setText("");
            if (hadQuery) {
                showIdleState();
                refreshCollectionsView();
            }
            collectionsSearchInput.requestFocus();
        });
        collectionsSearchToggle.setOnClickListener(v -> toggleCollectionsSearch());

        singlesSearchToggle.setOnClickListener(v -> toggleSinglesSearch());
        searchBtn.setOnClickListener(v -> doSearchFromInput());
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                doSearchFromInput();
                return true;
            }
            return false;
        });
        attachClearWatcher(searchInput, clearBtn);
        clearBtn.setOnClickListener(v -> {
            searchInput.setText("");
            showIdleState();
            searchInput.requestFocus();
            showKeyboard(searchInput);
        });
        historyClear.setOnClickListener(v -> {
            SearchHistory.clear(this);
            renderHistory();
            if (currentQuery.isEmpty()) showIdleState();
        });
    }

    private void attachClearWatcher(final EditText input, final View clear) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clear.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void styleSearchToggle(ImageView icon, boolean expanded) {
        if (icon == null) return;
        icon.animate().cancel();
        icon.setImageResource(expanded ? R.drawable.ic_close : R.drawable.ic_search);
        // 1.0.9: a tiny rotate + overshoot pop makes the expand/collapse state change clearer.
        icon.setAlpha(0.35f);
        icon.setScaleX(0.72f);
        icon.setScaleY(0.72f);
        icon.setRotation(expanded ? -45f : 45f);
        icon.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .rotation(0f)
                .setDuration(230)
                .setInterpolator(new OvershootInterpolator(1.9f))
                .start();
    }

    /** Smoothly unfolds/folds a search bar by animating its wrapper height, alpha and offset. */
    private void animateSearchWrap(final View wrap, final boolean expand, final Runnable onEnd) {
        if (wrap == null) return;
        final Runnable end = onEnd != null ? onEnd : () -> {
        };
        Object running = wrap.getTag();
        if (running instanceof Animator) ((Animator) running).cancel();
        wrap.animate().cancel();
        final int target = dp(SEARCH_WRAP_HEIGHT_DP);
        if (expand) {
            if (wrap.getVisibility() == View.VISIBLE && wrap.getHeight() >= target - dp(1)) {
                end.run();
                return;
            }
            ViewGroup.LayoutParams lp = wrap.getLayoutParams();
            lp.height = 0;
            wrap.setLayoutParams(lp);
            wrap.setVisibility(View.VISIBLE);
            wrap.setAlpha(0f);
            wrap.setTranslationY(-dp(10));
            ValueAnimator va = ValueAnimator.ofInt(0, target);
            va.setDuration(250);
            va.setInterpolator(new DecelerateInterpolator(1.8f));
            va.addUpdateListener(a -> {
                ViewGroup.LayoutParams p = wrap.getLayoutParams();
                p.height = (Integer) a.getAnimatedValue();
                wrap.setLayoutParams(p);
            });
            wrap.setTag(va);
            va.start();
            wrap.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> {
                        wrap.setTag(null);
                        end.run();
                    })
                    .start();
        } else {
            if (wrap.getVisibility() != View.VISIBLE) {
                end.run();
                return;
            }
            final int start = Math.max(wrap.getHeight(), dp(1));
            final boolean[] canceled = {false};
            ValueAnimator va = ValueAnimator.ofInt(start, 0);
            va.setDuration(200);
            va.setInterpolator(new DecelerateInterpolator(1.5f));
            va.addUpdateListener(a -> {
                ViewGroup.LayoutParams p = wrap.getLayoutParams();
                p.height = (Integer) a.getAnimatedValue();
                wrap.setLayoutParams(p);
            });
            va.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(Animator animation) {
                    canceled[0] = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (canceled[0]) return;
                    wrap.setTag(null);
                    ViewGroup.LayoutParams p = wrap.getLayoutParams();
                    p.height = 0;
                    wrap.setLayoutParams(p);
                    wrap.setVisibility(View.GONE);
                    wrap.setAlpha(1f);
                    wrap.setTranslationY(0f);
                    end.run();
                }
            });
            wrap.setTag(va);
            va.start();
            wrap.animate()
                    .alpha(0f)
                    .translationY(-dp(10))
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
    }

    private void focusSearchInput(final EditText input) {
        input.postDelayed(() -> {
            if (isFinishing()) return;
            input.requestFocus();
            showKeyboard(input);
        }, 260);
    }

    private void toggleRecommendSearch() {
        if (recommendSearchExpanded) {
            collapseRecommendSearch();
            return;
        }
        recommendSearchExpanded = true;
        styleSearchToggle(recommendSearchToggleIcon, true);
        animateSearchWrap(recommendSearchWrap, true, () -> focusSearchInput(recommendSearchInput));
    }

    private void collapseRecommendSearch() {
        if (!recommendSearchExpanded) return;
        recommendSearchExpanded = false;
        styleSearchToggle(recommendSearchToggleIcon, false);
        animateSearchWrap(recommendSearchWrap, false, () -> recommendSearchInput.clearFocus());
    }

    private void submitRecommendSearch() {
        String q = recommendSearchInput.getText() == null ? "" : recommendSearchInput.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, L10n.t("先输入歌曲、歌手或 UP 主名字"), Toast.LENGTH_SHORT).show();
            recommendSearchInput.requestFocus();
            showKeyboard(recommendSearchInput);
            return;
        }
        collapseRecommendSearch();
        hideKeyboard();
        launchSearch(q);
    }

    private void toggleCollectionsSearch() {
        if (collectionsSearchExpanded) {
            collapseCollectionsSearch();
            return;
        }
        collectionsSearchExpanded = true;
        styleSearchToggle(collectionsSearchToggleIcon, true);
        animateSearchWrap(collectionsSearchWrap, true, () -> focusSearchInput(collectionsSearchInput));
    }

    private void collapseCollectionsSearch() {
        if (!collectionsSearchExpanded) return;
        collectionsSearchExpanded = false;
        styleSearchToggle(collectionsSearchToggleIcon, false);
        animateSearchWrap(collectionsSearchWrap, false, () -> collectionsSearchInput.clearFocus());
    }

    private void submitCollectionsSearch() {
        String q = collectionsSearchInput.getText() == null ? "" : collectionsSearchInput.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, L10n.t("先输入歌曲、歌手或 UP 主名字"), Toast.LENGTH_SHORT).show();
            collectionsSearchInput.requestFocus();
            showKeyboard(collectionsSearchInput);
            return;
        }
        collapseCollectionsSearch();
        hideKeyboard();
        launchSearch(q);
    }

    private void toggleSinglesSearch() {
        if (singlesSearchExpanded) {
            collapseSinglesSearch();
            return;
        }
        expandSinglesSearch(true);
    }

    private void expandSinglesSearch(boolean focusInput) {
        singlesSearchExpanded = true;
        styleSearchToggle(singlesSearchToggleIcon, true);
        animateSearchWrap(singlesSearchWrap, true, () -> {
            if (focusInput) focusSearchInput(searchInput);
        });
    }

    private void collapseSinglesSearch() {
        if (!singlesSearchExpanded) return;
        singlesSearchExpanded = false;
        styleSearchToggle(singlesSearchToggleIcon, false);
        hideKeyboard();
        animateSearchWrap(singlesSearchWrap, false, () -> searchInput.clearFocus());
    }

    /** Used by Recommend/Collections search: song results always open on the Singles tab. */
    private void launchSearch(String keyword) {
        if (keyword == null) return;
        final String kw = keyword.trim();
        if (kw.isEmpty()) return;
        collapseRecommendSearch();
        collapseCollectionsSearch();
        switchTab(TAB_SINGLES);
        searchInput.setText(kw);
        searchInput.setSelection(kw.length());
        expandSinglesSearch(false);
        performSearch(kw, false);
    }

    private void setupChips() {
        chipContainer.removeAllViews();
        for (String keyword : HOT_KEYWORDS) {
            final String label = L10n.t(keyword);
            TextView chip = makeChip(label, false);
            chip.setOnClickListener(v -> {
                searchInput.setText(label);
                searchInput.setSelection(label.length());
                if (!singlesSearchExpanded) expandSinglesSearch(false);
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
                if (!singlesSearchExpanded) expandSinglesSearch(false);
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
            int tab = Math.max(TAB_RECOMMEND, Math.min(TAB_SETTINGS, index));
            if (tab != currentTab) applyTab(tab);
        });
        downloadEmptyAction.setOnClickListener(v -> {
            switchTab(TAB_SINGLES);
            searchInput.setText("");
            showIdleState();
            expandSinglesSearch(true);
        });
        setupInlineLinkDownload();
        applyTab(TAB_RECOMMEND);
    }

    // ---------------------------------------------------------------------
    // 1.0.9: inline Bilibili link download — input directly on Downloads page
    // ---------------------------------------------------------------------

    private void setupInlineLinkDownload() {
        if (downloadLinkInput == null || downloadLinkResolveBtn == null) return;
        downloadLinkInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (downloadLinkError != null && downloadLinkError.getVisibility() == View.VISIBLE) {
                    downloadLinkError.setVisibility(View.GONE);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        downloadLinkPasteBtn.setOnClickListener(v -> {
            pulseView(v, 0.9f);
            CharSequence clip = readClipboardText();
            if (clip == null || clip.toString().trim().isEmpty()) {
                showLinkError(L10n.t("剪贴板里没有文字，请先复制 B 站链接"));
                return;
            }
            String text = clip.toString().trim();
            downloadLinkInput.setText(text);
            downloadLinkInput.setSelection(text.length());
            downloadLinkError.setVisibility(View.GONE);
        });
        downloadLinkResolveBtn.setOnClickListener(v -> {
            pulseView(v, 0.94f);
            submitLinkDownload();
        });
        downloadLinkInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submitLinkDownload();
                return true;
            }
            return false;
        });
    }

    private void showLinkError(String message) {
        if (downloadLinkError == null) return;
        downloadLinkError.setText(message);
        downloadLinkError.setVisibility(View.VISIBLE);
    }

    private void setLinkResolving(boolean resolving) {
        linkResolving = resolving;
        if (downloadLinkInput != null) downloadLinkInput.setEnabled(!resolving);
        if (downloadLinkPasteBtn != null) {
            downloadLinkPasteBtn.setEnabled(!resolving);
            downloadLinkPasteBtn.setAlpha(resolving ? 0.5f : 1f);
        }
        if (downloadLinkResolveBtn != null) {
            downloadLinkResolveBtn.setEnabled(!resolving);
            downloadLinkResolveBtn.setAlpha(resolving ? 0.55f : 1f);
        }
        if (downloadLinkProgressRow != null) {
            downloadLinkProgressRow.setVisibility(resolving ? View.VISIBLE : View.GONE);
        }
        if (resolving && downloadLinkProgressText != null) {
            downloadLinkProgressText.setText(L10n.t("正在识别视频并解析…"));
        }
    }

    private void submitLinkDownload() {
        if (linkResolving || isFinishing()) return;
        String raw = downloadLinkInput.getText() == null ? "" : downloadLinkInput.getText().toString().trim();
        if (raw.isEmpty()) {
            showLinkError(L10n.t("请先粘贴 B 站视频链接或 BV 号"));
            downloadLinkInput.requestFocus();
            showKeyboard(downloadLinkInput);
            return;
        }
        hideKeyboard();
        downloadLinkError.setVisibility(View.GONE);
        setLinkResolving(true);
        BiliApi.get().resolveLinkAsync(raw, new BiliApi.Callback<Track>() {
            @Override
            public void onSuccess(Track track) {
                if (isFinishing()) return;
                setLinkResolving(false);
                downloadLinkInput.setText("");
                downloadLinkError.setVisibility(View.GONE);
                Toast.makeText(MainActivity.this,
                        L10n.fmt("已识别：%s", track.title), Toast.LENGTH_SHORT).show();
                DownloadDialogs.show(MainActivity.this, track);
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) return;
                setLinkResolving(false);
                showLinkError(message == null || message.isEmpty()
                        ? L10n.t("解析失败，请检查链接后重试") : message);
            }
        });
    }

    private CharSequence readClipboardText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return null;
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        return clip.getItemAt(0).coerceToText(this);
    }

    /** Small scale bounce used by cards and buttons to make taps feel responsive. */
    private void pulseView(View view, float fromScale) {
        if (view == null) return;
        view.animate().cancel();
        view.setScaleX(fromScale);
        view.setScaleY(fromScale);
        view.animate().scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(new OvershootInterpolator(1.8f)).start();
    }

    private void setupMiniPlayer() {
        miniPlayer.setOnClickListener(v -> {
            if (playback.current() != null) {
                pulseView(miniPlayer, 0.985f);
                startActivity(new Intent(this, PlayerActivity.class));
            }
        });
        miniPlay.setOnClickListener(v -> {
            pulseView(v, 0.82f);
            playback.toggle();
        });
        miniNext.setOnClickListener(v -> {
            if (playback.canNext()) playback.next();
        });
    }

    private void switchTab(int tab) {
        tab = Math.max(TAB_RECOMMEND, Math.min(TAB_SETTINGS, tab));
        bottomNav.setSelectedTab(tab, true);
        applyTab(tab);
    }

    private void applyTab(int tab) {
        tab = Math.max(TAB_RECOMMEND, Math.min(TAB_SETTINGS, tab));
        boolean changed = navApplied && tab != currentTab;
        int oldTab = currentTab;
        currentTab = tab;

        if (tab != TAB_RECOMMEND) collapseRecommendSearch();
        if (tab != TAB_COLLECTIONS) {
            collapseCollectionsSearch();
            if (collectionDetailVisible) closeCollectionDetail();
        }

        View[] pages = {searchPage, singlesPage, collectionsPage, downloadsPage, settingsPage};
        for (View page : pages) {
            if (page == null) continue;
            page.animate().cancel();
            page.setAlpha(1f);
            page.setTranslationY(0f);
        }
        searchPage.setVisibility(tab == TAB_SINGLES ? View.VISIBLE : View.GONE);
        singlesPage.setVisibility(tab == TAB_RECOMMEND ? View.VISIBLE : View.GONE);
        collectionsPage.setVisibility(tab == TAB_COLLECTIONS ? View.VISIBLE : View.GONE);
        downloadsPage.setVisibility(tab == TAB_DOWNLOADS ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        View visiblePage = tab == TAB_RECOMMEND ? singlesPage
                : tab == TAB_SINGLES ? searchPage
                : tab == TAB_COLLECTIONS ? collectionsPage
                : tab == TAB_DOWNLOADS ? downloadsPage : settingsPage;
        if (changed) animatePageIn(visiblePage, tab > oldTab ? 1 : -1);
        navApplied = true;

        LiquidNavView.styleTab(navRecommend, navRecommendIcon, navRecommendText, tab == TAB_RECOMMEND);
        LiquidNavView.styleTab(navSingles, navSinglesIcon, navSinglesText, tab == TAB_SINGLES);
        LiquidNavView.styleTab(navCollections, navCollectionsIcon, navCollectionsText, tab == TAB_COLLECTIONS);
        LiquidNavView.styleTab(navDownloads, navDownloadsIcon, navDownloadsText, tab == TAB_DOWNLOADS);
        LiquidNavView.styleTab(navSettings, navSettingsIcon, navSettingsText, tab == TAB_SETTINGS);

        hideKeyboard();

        if (tab == TAB_RECOMMEND) {
            if (!singlesLoaded && !singlesLoading) {
                if (singlesChannel == 0) loadRankingSingles(); else loadSinglesPage(1, false, true);
            }
        }
        if (tab == TAB_SINGLES) {
            if (currentQuery.isEmpty()) {
                showIdleState();
                if (singlesRanking.isEmpty() && !rankingLoaded && !singlesLoading) {
                    loadRankingSingles();
                }
            } else {
                updateSearchResultUi();
            }
        }
        if (tab == TAB_COLLECTIONS) {
            if (!collectionDetailVisible) refreshCollectionsView();
        }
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

    /** 1.0.9: a restrained slide + fade when switching tabs, direction follows the nav order. */
    private void animatePageIn(View page, int direction) {
        if (page == null) return;
        page.animate().cancel();
        page.setAlpha(0f);
        page.setTranslationY(dp(10) * direction);
        page.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(1.7f))
                .start();
    }

    // 1.0.8: the bottom nav stays fixed; search expands from the top-right icon instead.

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

    /** Singles start page: popular songs from the already-filtered ranking, plus hot chips/history. */
    private void showIdleState() {
        currentQuery = "";
        searchLoading = false;
        searchError = false;
        searchSubtitle = "";
        requestSeq++;
        hasMore = false;
        loadingMore = false;
        tracks.clear();
        loadingState.setVisibility(View.GONE);
        emptyState.setVisibility(View.GONE);
        hotChipsScroll.setVisibility(View.VISIBLE);
        trackList.scrollToPosition(0);

        if (!singlesRanking.isEmpty()) {
            int count = Math.min(30, singlesRanking.size());
            tracks.addAll(singlesRanking.subList(0, count));
            trackAdapter.setItems(tracks);
            trackAdapter.setFooterState(TrackAdapter.FOOTER_END);
            historyPanel.setVisibility(View.GONE);
            trackList.setVisibility(View.VISIBLE);
            sectionTitle.setText(L10n.t("热门单曲"));
            sectionSubtitle.setText(L10n.t("点右上角搜索更多，或直接点一首开始听"));
            prefetchVisibleTracks(trackAdapter, trackList, tracks);
            return;
        }

        trackAdapter.setItems(tracks);
        trackList.setVisibility(View.INVISIBLE);
        sectionTitle.setText(L10n.t("单曲"));
        List<String> history = SearchHistory.list(this);
        if (history.isEmpty()) {
            historyPanel.setVisibility(View.GONE);
            sectionSubtitle.setText(L10n.t("搜索你喜欢的歌曲、歌手或 UP 主"));
            showEmpty(L10n.t("搜点什么好呢"),
                    L10n.t("点右上角搜索图标，输入歌曲或歌手名\n也可以点上面的热门词试试"),
                    null, null);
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
            searchLoading = true;
            searchError = false;
            searchErrorMsg = "";
            searchSubtitle = "";
            tracks.clear();
            trackAdapter.setItems(tracks);
            hideEmpty();
            historyPanel.setVisibility(View.GONE);
            hotChipsScroll.setVisibility(View.GONE);
            trackList.setVisibility(View.INVISIBLE);
            SearchHistory.add(this, kw);
            updateSearchResultUi();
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

    /** Renders the song results area on the Singles page (loading, error, empty or list). */
    private void updateSearchResultUi() {
        if (currentQuery.isEmpty()) return;
        boolean loading = searchLoading;
        loadingState.setVisibility(loading ? View.VISIBLE : View.GONE);
        sectionTitle.setText("「" + currentQuery + "」");
        if (loading) {
            trackList.setVisibility(View.INVISIBLE);
            emptyState.setVisibility(View.GONE);
            sectionSubtitle.setText(L10n.t("正在搜索并联想相关歌曲…"));
            return;
        }
        if (searchError) {
            trackList.setVisibility(View.INVISIBLE);
            sectionSubtitle.setText(L10n.t("搜索失败"));
            String msg = searchErrorMsg == null || searchErrorMsg.isEmpty()
                    ? L10n.t("请检查网络后重试") : searchErrorMsg;
            showEmpty(L10n.t("搜索失败"), L10n.fmt("%s\n检查网络后再试一次", msg), L10n.t("重新搜索"),
                    v -> performSearch(currentQuery, false));
            return;
        }
        if (tracks.isEmpty()) {
            trackList.setVisibility(View.INVISIBLE);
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
            sectionSubtitle.setText(searchSubtitle);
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
                searchLoading = false;
                searchError = false;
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
                    searchSubtitle = L10n.fmt("已加载 %d 首歌曲 · 点歌曲行即可播放", tracks.size());
                    updateSearchResultUi();
                } else {
                    tracks.clear();
                    if (result.tracks != null) tracks.addAll(result.tracks);
                    hasMore = result.hasMore && !tracks.isEmpty();
                    trackAdapter.setItems(tracks);
                    trackAdapter.setFooterState(hasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                    String expansion = expansionLabel(result.expandedTerms, kw);
                    if (!expansion.isEmpty()) {
                        searchSubtitle = L10n.fmt("已筛出 %d 首歌曲 · 已联想「%s」", tracks.size(), expansion);
                    } else {
                        searchSubtitle = L10n.fmt("已筛出 %d 首歌曲 · 点歌曲行即可播放", tracks.size());
                    }
                    updateSearchResultUi();
                    trackList.scrollToPosition(0);
                }
                prefetchVisibleTracks(trackAdapter, trackList, tracks);
                if (!append) {
                    hideKeyboard();
                }
                updatePlaybackUi();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || seq != requestSeq || !kw.equals(currentQuery)) return;
                loadingMore = false;
                searchLoading = false;
                loadingState.setVisibility(View.GONE);
                String msg = message == null || message.isEmpty() ? L10n.t("请检查网络后重试") : message;
                if (append) {
                    hasMore = false;
                    trackAdapter.setFooterState(TrackAdapter.FOOTER_END);
                    Toast.makeText(MainActivity.this, L10n.fmt("加载更多失败：%s", msg), Toast.LENGTH_SHORT).show();
                } else {
                    searchError = true;
                    searchErrorMsg = msg;
                    tracks.clear();
                    trackAdapter.setItems(tracks);
                    updateSearchResultUi();
                }
            }
        };
    }

    /**
     * 1.0.2: pre-fetch video detail (pages / collection) for the rows near the viewport so a tap
     * only needs a single play-url request. Duplicate requests are ignored by BiliApi.
     */
    private void prefetchVisibleTracks(TrackAdapter adapter, RecyclerView rv, List<Track> list) {
        if (api == null || adapter == null || rv == null || list == null || list.isEmpty()) return;
        RecyclerView.LayoutManager lm = rv.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) return;
        LinearLayoutManager linear = (LinearLayoutManager) lm;
        int first = Math.max(0, linear.findFirstVisibleItemPosition());
        int last = Math.min(list.size() - 1, linear.findLastVisibleItemPosition() + 8);
        if (first < 0 || last < first) return;
        for (int i = first; i <= last; i++) {
            final Track t = list.get(i);
            if (t == null || t.pageCount > 0 || t.isLocal()) continue;
            final int index = i;
            api.prefetchAsync(t, () -> {
                if (isFinishing() || index >= list.size() || list.get(index) != t) return;
                adapter.notifyItemChanged(index);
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

    private void playTrackList(List<Track> list, int position) {
        if (list == null || position < 0 || position >= list.size()) return;
        hideKeyboard();
        playback.playQueue(new ArrayList<>(list), position);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override
    public void onTrackClick(int position) {
        if (position < 0 || position >= tracks.size()) return;
        playTrackList(tracks, position);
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
        String playingKey = cur != null && !cur.isLocal() ? cur.cacheKey() : "";
        trackAdapter.setPlayback(playingKey, playing);
        if (singlesAdapter != null) singlesAdapter.setPlayback(playingKey, playing);
        if (collectionTrackAdapter != null) collectionTrackAdapter.setPlayback(playingKey, playing);

        if (cur == null) {
            miniPlayer.animate().cancel();
            if (miniPlayer.getVisibility() == View.VISIBLE) {
                miniPlayer.animate().alpha(0f).translationY(dp(10)).setDuration(160)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> {
                            if (playback.current() == null) {
                                miniPlayer.setVisibility(View.GONE);
                                miniPlayer.setAlpha(1f);
                                miniPlayer.setTranslationY(0f);
                            }
                        }).start();
            }
            lastMiniPlaying = null;
            refreshDownloads();
            return;
        }
        miniPlayer.animate().cancel();
        if (miniPlayer.getVisibility() != View.VISIBLE) {
            miniPlayer.setVisibility(View.VISIBLE);
            miniPlayer.setAlpha(0f);
            miniPlayer.setTranslationY(dp(12));
            miniPlayer.animate().alpha(1f).translationY(0f).setDuration(250)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        } else if (miniPlayer.getAlpha() < 1f) {
            miniPlayer.animate().alpha(1f).translationY(0f).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        miniTitle.setText(cur.displayTitle());
        String sub = cur.author == null ? "" : cur.author;
        if (cur.isLocal()) sub = sub.isEmpty() ? L10n.t("本地音频") : L10n.fmt("%s · 本地音频", sub);
        miniAuthor.setText(sub);
        miniPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (lastMiniPlaying != null && lastMiniPlaying != playing) {
            miniPlay.animate().cancel();
            miniPlay.setScaleX(0.72f);
            miniPlay.setScaleY(0.72f);
            miniPlay.animate().scaleX(1f).scaleY(1f).setDuration(250)
                    .setInterpolator(new OvershootInterpolator(2.0f)).start();
        }
        lastMiniPlaying = playing;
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
    public void onBackPressed() {
        if (currentTab == TAB_COLLECTIONS && collectionDetailVisible) {
            showCollectionsHome();
            return;
        }
        if (currentTab == TAB_RECOMMEND && recommendSearchExpanded) {
            collapseRecommendSearch();
            return;
        }
        if (currentTab == TAB_COLLECTIONS && collectionsSearchExpanded) {
            collapseCollectionsSearch();
            return;
        }
        if (currentTab == TAB_SINGLES && singlesSearchExpanded) {
            collapseSinglesSearch();
            return;
        }
        if (currentTab != TAB_RECOMMEND) {
            switchTab(TAB_RECOMMEND);
            return;
        }
        super.onBackPressed();
    }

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