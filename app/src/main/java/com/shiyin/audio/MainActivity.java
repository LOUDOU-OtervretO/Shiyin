package com.shiyin.audio;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ScrollView;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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
import com.shiyin.audio.ui.DiscoverAdapters;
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
    private static final class SceneDef {
        final String title, symbol, tag, sub, query;
        final int startColor, endColor;
        SceneDef(String title, String symbol, String tag, String sub, String query, int startColor, int endColor) {
            this.title = title;
            this.symbol = symbol;
            this.tag = tag;
            this.sub = sub;
            this.query = query;
            this.startColor = startColor;
            this.endColor = endColor;
        }
    }

    private static final SceneDef[] DISCOVER_SCENES = {
            new SceneDef("学习专注", "LO-FI", "学习", "专注刷题也能听的节奏", "Lo-Fi 纯音乐", 0xFF6366F1, 0xFF3B82F6),
            new SceneDef("通勤路上", "DRIVE", "通勤", "车窗外的城市旋律", "华语热歌", 0xFF06B6D4, 0xFF2563EB),
            new SceneDef("运动燃脂", "GYM", "运动", "燃起来的鼓点与吉他", "燃向摇滚歌曲", 0xFFEF4444, 0xFFF97316),
            new SceneDef("深夜港乐", "NIGHT", "港乐", "夜里最动人的粤语情歌", "粤语情歌", 0xFF6D28D9, 0xFF1E1B4B),
            new SceneDef("二次元", "ACG", "动漫", "开口跪的动漫名曲", "动漫主题曲", 0xFFEC4899, 0xFF8B5CF6),
            new SceneDef("国风戏腔", "CN-POP", "国风", "婉转戏腔与东方诗意", "国风戏腔歌曲", 0xFFD97706, 0xFF9A3412),
            new SceneDef("欧美热单", "POP", "欧美", "循环一整天的英文热单", "欧美流行英文歌", 0xFF10B981, 0xFF0F766E),
            new SceneDef("纯音助眠", "SLEEP", "助眠", "轻柔钢琴陪你入眠", "钢琴纯音乐", 0xFF64748B, 0xFF1E293B)
    };

    private static final SceneDef[] DAILY_THEMES = {
            new SceneDef("周一提神华语", "MON", "华语", "开启新一周的旋律", "华语热歌", 0xFFFF6B9D, 0xFF8B5CF6),
            new SceneDef("日系治愈时刻", "TUE", "日系", "温柔嗓音陪你放松", "日语治愈歌曲", 0xFFEC4899, 0xFF6366F1),
            new SceneDef("欧美流行金曲", "WED", "欧美", "耳机里的国际热单", "欧美流行歌曲", 0xFF3B82F6, 0xFF06B6D4),
            new SceneDef("港乐时光机", "THU", "港乐", "百听不厌的港乐浪漫，越夜越动听", "粤语经典", 0xFFF59E0B, 0xFFDB2777),
            new SceneDef("周末前夜派对", "FRI", "派对", "把节奏开到最大", "电音嗨歌", 0xFF8B5CF6, 0xFFEC4899),
            new SceneDef("二次元神曲祭", "SAT", "ACG", "热血与泪目的主题曲", "动漫OP神曲", 0xFFEF4444, 0xFFF97316),
            new SceneDef("周末慵懒午后", "SUN", "轻音", "慢下来的松弛时光", "民谣歌曲", 0xFF14B8A6, 0xFF22C55E)
    };

    private static final int REQ_NOTIFICATIONS = 1001;
    /** 1.1.1.1: Recommend / Music (Singles + Collections fusion) / Downloads / Settings. */
    private static final int TAB_RECOMMEND = 0;
    private static final int TAB_SINGLES = 1; // 音乐融合页
    private static final int TAB_DOWNLOADS = 2;
    private static final int TAB_SETTINGS = 3;
    private static final String STATE_TAB = "current_tab";
    private static final int TAB_COUNT = 4;
    private static final int MUSIC_SEG_SINGLES = 0;
    private static final int MUSIC_SEG_COLLECTIONS = 1;

    private static final long SEARCH_MORPH_DURATION_MS = 330L;

    private View pageHost;
    /** 1.0.8: the former search page is now the "Singles" page with an expandable search bar. */
    private View searchPage;
    private View singlesPage;
    private View recommendSearchToggle;
    private ImageView recommendSearchToggleIcon;
    private View recommendSearchInner;
    private View recommendHeaderBrand;
    private EditText recommendSearchInput;
    private View recommendClearBtn;
    private View recommendSearchGo;
    private View singlesSearchToggle;
    private ImageView singlesSearchToggleIcon;
    private View singlesSearchInner;
    private View singlesHeaderBrand;
    private View collectionsSearchToggle;
    private ImageView collectionsSearchToggleIcon;
    private View collectionsSearchInner;
    private View collectionsHeaderBrand;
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

    private View fadingOutPage;
    private ScrollView recommendHomeScroll;
    private android.widget.GridLayout recSceneGrid;
    private TextView recHeroTitle, recHeroSub, recHeroMeta, recHeroPlay, recHeroNext, recRankSub, recRankPlayAll;
    private ShapeableImageView recHeroCover;
    private RecyclerView recRankStrip, recArtistStrip, recMixStrip, recDetailList, recMixGrid;
    private TextView recMixGridFooter;
    private View recDetailPage, recDetailLoading, recDetailEmpty, recDetailBack, recDetailRetry;
    private TextView recDetailHeading, recDetailSubheading, recDetailTitle, recDetailDesc, recDetailPlayAll, recDetailCount;
    private TextView recDetailSymbol, recDetailTag, recDetailEmptyTitle, recDetailEmptySub;
    private LinearLayout recDetailBanner;
    private FrameLayout recDetailArt;
    private DiscoverAdapters.RankAdapter recRankAdapter;
    private DiscoverAdapters.ArtistAdapter recArtistAdapter;
    private DiscoverAdapters.MixAdapter recMixAdapter;
    private DiscoverAdapters.MixGridAdapter recMixGridAdapter;
    private TrackAdapter recDetailAdapter;
    private final List<Track> heroTracks = new ArrayList<>();
    private final List<Track> rankTracks = new ArrayList<>();
    private final List<Track> mixTracks = new ArrayList<>();
    private final List<Track> mixGridTracks = new ArrayList<>();
    private int mixGridPage = 1, mixGridReqSeq = 0;
    private boolean mixGridLoading = false, mixGridHasMore = true;
    private int recDetailAutoFills = 0;
    private final java.util.ArrayDeque<Runnable> discoverNetQueue = new java.util.ArrayDeque<>();
    private boolean discoverNetBusy = false;
    private long discoverLastFinishAt = 0L;
    private final android.os.Handler discoverHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable discoverPumpRunnable = this::pumpDiscoverQueue;
    private final List<Track> recDetailTracks = new ArrayList<>();
    private final List<DiscoverAdapters.ArtistItem> discoverArtists = new ArrayList<>();
    private int heroThemeIndex = -1;
    private int heroReqSeq = 0;
    private boolean heroLoading = false, mixLoading = false;
    private boolean recDetailVisible = false, recDetailLoadingNow = false, recDetailHasMore = true;
    private int recDetailPageNum = 1, recDetailReqSeq = 0;
    private String recDetailQuery = "";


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
    private View musicPage;
    private LinearLayout musicSegmentTrack;
    private TextView musicSegSingles;
    private TextView musicSegCollections;
    private TextView musicHeaderTitle;
    private TextView musicHeaderSubtitle;
    private int musicSegment = MUSIC_SEG_SINGLES;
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
    private final List<Track> singlesRanking = new ArrayList<>();
    private boolean singlesLoading = false;
    private boolean rankingLoaded = false;
    private int rankingReqSeq = 0;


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
        setupMusicSegment();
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
        musicPage = findViewById(R.id.musicPage);
        musicSegmentTrack = findViewById(R.id.musicSegmentTrack);
        musicSegSingles = findViewById(R.id.musicSegSingles);
        musicSegCollections = findViewById(R.id.musicSegCollections);
        musicHeaderTitle = findViewById(R.id.musicHeaderTitle);
        musicHeaderSubtitle = findViewById(R.id.musicHeaderSubtitle);
        singlesPage = findViewById(R.id.singlesPage);
        recommendSearchToggle = findViewById(R.id.recommendSearchToggle);
        recommendSearchToggleIcon = findViewById(R.id.recommendSearchToggleIcon);
        recommendSearchInner = findViewById(R.id.recommendSearchInner);
        recommendHeaderBrand = findViewById(R.id.recommendHeaderBrand);
        recommendSearchInput = findViewById(R.id.recommendSearchInput);
        recommendClearBtn = findViewById(R.id.recommendClearBtn);
        recommendSearchGo = findViewById(R.id.recommendSearchGo);
        singlesSearchToggle = findViewById(R.id.singlesSearchToggle);
        singlesSearchToggleIcon = findViewById(R.id.singlesSearchToggleIcon);
        singlesSearchInner = findViewById(R.id.singlesSearchInner);
        singlesHeaderBrand = findViewById(R.id.singlesHeaderBrand);
        collectionsSearchToggle = findViewById(R.id.collectionsSearchToggle);
        collectionsSearchToggleIcon = findViewById(R.id.collectionsSearchToggleIcon);
        collectionsSearchInner = findViewById(R.id.collectionsSearchInner);
        collectionsHeaderBrand = findViewById(R.id.collectionsHeaderBrand);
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

        recommendHomeScroll = findViewById(R.id.recommendHomeScroll);
        recSceneGrid = findViewById(R.id.recSceneGrid);
        recHeroTitle = findViewById(R.id.recHeroTitle);
        recHeroSub = findViewById(R.id.recHeroSub);
        recHeroMeta = findViewById(R.id.recHeroMeta);
        recHeroCover = findViewById(R.id.recHeroCover);
        recHeroPlay = findViewById(R.id.recHeroPlay);
        recHeroNext = findViewById(R.id.recHeroNext);
        recRankSub = findViewById(R.id.recRankSub);
        recRankPlayAll = findViewById(R.id.recRankPlayAll);
        recRankStrip = findViewById(R.id.recRankStrip);
        recArtistStrip = findViewById(R.id.recArtistStrip);
        recMixStrip = findViewById(R.id.recMixStrip);
        recMixGrid = findViewById(R.id.recMixGrid);
        recMixGridFooter = findViewById(R.id.recMixGridFooter);
        recDetailPage = findViewById(R.id.recDetailPage);
        recDetailHeading = findViewById(R.id.recDetailHeading);
        recDetailSubheading = findViewById(R.id.recDetailSubheading);
        recDetailBanner = findViewById(R.id.recDetailBanner);
        recDetailArt = findViewById(R.id.recDetailArt);
        recDetailSymbol = findViewById(R.id.recDetailSymbol);
        recDetailTag = findViewById(R.id.recDetailTag);
        recDetailTitle = findViewById(R.id.recDetailTitle);
        recDetailDesc = findViewById(R.id.recDetailDesc);
        recDetailPlayAll = findViewById(R.id.recDetailPlayAll);
        recDetailCount = findViewById(R.id.recDetailCount);
        recDetailList = findViewById(R.id.recDetailList);
        recDetailLoading = findViewById(R.id.recDetailLoading);
        recDetailEmpty = findViewById(R.id.recDetailEmpty);
        recDetailEmptyTitle = findViewById(R.id.recDetailEmptyTitle);
        recDetailEmptySub = findViewById(R.id.recDetailEmptySub);
        recDetailBack = findViewById(R.id.recDetailBack);
        recDetailRetry = findViewById(R.id.recDetailRetry);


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

    /** 1.1.1.1: four labeled tabs (Recommend / Music / Downloads / Settings), compact and font-safe. */
    private void applyNavLabelStyle() {
        int lang = L10n.lang();
        boolean en = lang == L10n.LANG_EN;
        boolean tw = lang == L10n.LANG_ZH_TW;
        if (en) {
            navRecommendText.setText("Picks");
            navSinglesText.setText("Music");
            navDownloadsText.setText("Saved");
            navSettingsText.setText("Settings");
        } else if (tw) {
            navRecommendText.setText("推薦");
            navSinglesText.setText("音樂");
            navDownloadsText.setText("下載");
            navSettingsText.setText("設定");
        } else {
            navRecommendText.setText("推荐");
            navSinglesText.setText("音乐");
            navDownloadsText.setText("下载");
            navSettingsText.setText("设置");
        }
        TextView[] labels = {navRecommendText, navSinglesText, navDownloadsText, navSettingsText};
        for (TextView tv : labels) {
            tv.setTextSize(en ? 10.8f : 11.2f);
            tv.setIncludeFontPadding(false);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tv.getLayoutParams();
            lp.setMarginStart(0);
            lp.setMarginEnd(0);
            lp.topMargin = dp(2);
            tv.setLayoutParams(lp);
        }
        int iconSize = dp(en ? 21 : 22);
        setNavIconSize(navRecommendIcon, iconSize);
        setNavIconSize(navSinglesIcon, iconSize);
        setNavIconSize(navDownloadsIcon, iconSize);
        setNavIconSize(navSettingsIcon, iconSize);

        if (musicHeaderTitle != null) musicHeaderTitle.setText(L10n.t("音乐"));
        if (musicHeaderSubtitle != null) musicHeaderSubtitle.setText(L10n.t("单曲与合集 · 融合听"));
        if (musicSegSingles != null) musicSegSingles.setText(L10n.t("单曲"));
        if (musicSegCollections != null) musicSegCollections.setText(L10n.t("合集"));
    }

    private void setNavIconSize(ImageView icon, int sizePx) {
        if (icon == null) return;
        ViewGroup.LayoutParams lp = icon.getLayoutParams();
        lp.width = sizePx;
        lp.height = sizePx;
        icon.setLayoutParams(lp);
    }

    // ------------------------------------------------------------------
    // 1.1.1.1: fused Music page (Singles + Collections) segment control
    // ------------------------------------------------------------------

    private void setupMusicSegment() {
        musicSegSingles.setOnClickListener(v -> selectMusicSegment(MUSIC_SEG_SINGLES));
        musicSegCollections.setOnClickListener(v -> selectMusicSegment(MUSIC_SEG_COLLECTIONS));
        applyMusicSegmentUi();
    }

    private void selectMusicSegment(int seg) {
        if (seg != MUSIC_SEG_SINGLES && seg != MUSIC_SEG_COLLECTIONS) return;
        boolean changed = musicSegment != seg;
        musicSegment = seg;
        hideKeyboard();
        if (seg == MUSIC_SEG_SINGLES) {
            if (collectionDetailVisible) closeCollectionDetail();
        } else {
            if (!collectionDetailVisible) refreshCollectionsView();
        }
        applyMusicSegmentUi();
        if (changed) {
            View panel = seg == MUSIC_SEG_SINGLES ? searchPage : collectionsPage;
            panel.animate().cancel();
            panel.setAlpha(0f);
            panel.setTranslationY(dp(8));
            panel.animate().alpha(1f).translationY(0f).setDuration(210)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
    }

    private void applyMusicSegmentUi() {
        if (musicSegmentTrack == null || musicSegSingles == null || musicSegCollections == null) return;
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setShape(GradientDrawable.RECTANGLE);
        trackBg.setCornerRadius(dp(18));
        trackBg.setColor(ContextCompat.getColor(this, R.color.glass_fill));
        trackBg.setStroke(dp(1), ContextCompat.getColor(this, R.color.glass_stroke_soft));
        musicSegmentTrack.setBackground(trackBg);

        styleMusicSegmentButton(musicSegSingles, musicSegment == MUSIC_SEG_SINGLES);
        styleMusicSegmentButton(musicSegCollections, musicSegment == MUSIC_SEG_COLLECTIONS);

        boolean singlesVisible = musicSegment == MUSIC_SEG_SINGLES;
        if (searchPage.getVisibility() != (singlesVisible ? View.VISIBLE : View.GONE)) {
            searchPage.setVisibility(singlesVisible ? View.VISIBLE : View.GONE);
        }
        if (collectionsPage.getVisibility() != (singlesVisible ? View.GONE : View.VISIBLE)) {
            collectionsPage.setVisibility(singlesVisible ? View.GONE : View.VISIBLE);
        }
    }

    private void styleMusicSegmentButton(TextView btn, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(15));
        if (active) {
            bg.setColor(ContextCompat.getColor(this, R.color.chip_active_fill));
            bg.setStroke(dp(1), ContextCompat.getColor(this, R.color.chip_active_stroke));
            btn.setTextColor(ContextCompat.getColor(this, R.color.accent_text));
        } else {
            bg.setColor(Color.TRANSPARENT);
            btn.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        }
        btn.setBackground(bg);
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
        discoverArtists.clear();
        discoverArtists.addAll(DiscoverAdapters.defaultArtists());

        if (heroThemeIndex < 0) {
            int dow = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK);
            heroThemeIndex = (dow + 5) % 7; // Monday = 0 .. Sunday = 6
        }

        recRankAdapter = new DiscoverAdapters.RankAdapter(new DiscoverAdapters.RankAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                if (position >= 0 && position < rankTracks.size()) playTrackList(rankTracks, position);
            }
        });
        recRankStrip.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        recRankStrip.setAdapter(recRankAdapter);
        recRankStrip.setItemAnimator(null);
        recRankStrip.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                super.onScrolled(rv, dx, dy);
                if (dx > 0) prefetchVisibleTracks(recRankAdapter, recRankStrip, rankTopPreview());
            }
        });

        recArtistAdapter = new DiscoverAdapters.ArtistAdapter(new DiscoverAdapters.ArtistAdapter.Listener() {
            @Override
            public void onArtistClick(DiscoverAdapters.ArtistItem item) {
                SceneDef sc = new SceneDef(item.name, item.symbol, item.shortTag, item.slogan,
                        item.query, item.startColor, item.endColor);
                openDiscoverDetail(sc, false);
            }
        });
        recArtistAdapter.setItems(discoverArtists);
        recArtistStrip.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        recArtistStrip.setAdapter(recArtistAdapter);
        recArtistStrip.setItemAnimator(null);

        recMixAdapter = new DiscoverAdapters.MixAdapter(new DiscoverAdapters.MixAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                if (position >= 0 && position < mixTracks.size()) playTrackList(mixTracks, position);
            }
        });
        recMixStrip.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        recMixStrip.setAdapter(recMixAdapter);
        recMixStrip.setItemAnimator(null);
        recMixStrip.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                super.onScrolled(rv, dx, dy);
                if (dx != 0) prefetchVisibleTracks(recMixAdapter, recMixStrip, mixTracks);
            }
        });

        recDetailAdapter = new TrackAdapter(new TrackAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                if (position >= 0 && position < recDetailTracks.size()) playTrackList(recDetailTracks, position);
            }

            @Override
            public void onTrackDownload(int position) {
                if (position >= 0 && position < recDetailTracks.size()) {
                    DownloadDialogs.show(MainActivity.this, recDetailTracks.get(position));
                }
            }
        });
        recDetailList.setLayoutManager(new LinearLayoutManager(this));
        recDetailList.setAdapter(recDetailAdapter);
        recDetailList.setItemAnimator(null);
        recDetailList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                super.onScrolled(rv, dx, dy);
                if (dy <= 0) return;
                prefetchVisibleTracks(recDetailAdapter, recDetailList, recDetailTracks);
                RecyclerView.LayoutManager rawLm = rv.getLayoutManager();
                if (!(rawLm instanceof LinearLayoutManager)) return;
                LinearLayoutManager lm = (LinearLayoutManager) rawLm;
                if (!recDetailLoadingNow && recDetailHasMore
                        && lm.findLastVisibleItemPosition() >= recDetailTracks.size() - 4) {
                    loadDiscoverDetailPage(recDetailPageNum + 1, true);
                }
            }
        });

        recMixGridAdapter = new DiscoverAdapters.MixGridAdapter(new DiscoverAdapters.MixGridAdapter.Listener() {
            @Override
            public void onTrackClick(int position) {
                if (position >= 0 && position < mixGridTracks.size()) playTrackList(mixGridTracks, position);
            }
        });
        recMixGrid.setLayoutManager(new GridLayoutManager(this, 2));
        recMixGrid.setAdapter(recMixGridAdapter);
        recMixGrid.setItemAnimator(null);
        recMixGrid.setNestedScrollingEnabled(false);
        recMixGridFooter.setOnClickListener(v -> loadMoreDiscoverMixGrid());
        if (recommendHomeScroll != null) {
            recommendHomeScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                View child = recommendHomeScroll.getChildCount() > 0 ? recommendHomeScroll.getChildAt(0) : null;
                if (child == null || mixGridLoading || !mixGridHasMore) return;
                if (scrollY + recommendHomeScroll.getHeight() + dp(160) >= child.getHeight()) {
                    loadMoreDiscoverMixGrid();
                }
            });
        }

        buildSceneGrid();

        recHeroPlay.setOnClickListener(v -> {
            if (heroTracks.isEmpty()) {
                loadHeroTracks();
                return;
            }
            playTrackList(heroTracks, 0);
        });
        recHeroCover.setOnClickListener(v -> {
            if (!heroTracks.isEmpty()) playTrackList(heroTracks, 0);
        });
        recHeroNext.setOnClickListener(v -> {
            heroThemeIndex = (heroThemeIndex + 1) % DAILY_THEMES.length;
            applyHeroTexts();
            loadHeroTracks();
        });
        recRankPlayAll.setOnClickListener(v -> {
            if (rankTracks.isEmpty()) {
                loadRankingSingles();
                return;
            }
            playTrackList(rankTracks, 0);
        });

        recDetailBack.setOnClickListener(v -> closeDiscoverDetail());
        recDetailPlayAll.setOnClickListener(v -> {
            if (recDetailTracks.isEmpty()) {
                loadDiscoverDetailPage(1, false);
                return;
            }
            playTrackList(recDetailTracks, 0);
        });
        recDetailRetry.setOnClickListener(v -> loadDiscoverDetailPage(1, false));

        applyHeroTexts();
        loadDiscoverHomeIfNeeded();
    }

    private void buildSceneGrid() {
        recSceneGrid.removeAllViews();
        int screenDp = getResources().getConfiguration().screenWidthDp;
        if (screenDp <= 0) screenDp = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        int cols = screenDp >= 860 ? 8 : 4;
        recSceneGrid.setColumnCount(cols);

        for (int i = 0; i < DISCOVER_SCENES.length; i++) {
            final SceneDef sc = DISCOVER_SCENES[i];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pH = dp(12);
            int pV = dp(9);
            card.setPadding(pH, pV, pH, pV);
            card.setBackground(DiscoverAdapters.gradient(sc.startColor, sc.endColor, dp(16)));
            card.setClickable(true);
            card.setFocusable(true);

            TextView symbol = new TextView(this);
            symbol.setText(L10n.t(sc.symbol));
            symbol.setTextColor(0xE6FFFFFF);
            symbol.setTextSize(10f);
            symbol.setTypeface(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL));
            symbol.setSingleLine(true);
            LinearLayout.LayoutParams symLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            card.addView(symbol, symLp);

            TextView title = new TextView(this);
            title.setText(L10n.t(sc.title));
            title.setTextColor(0xFFFFFFFF);
            title.setTextSize(14f);
            title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            title.setSingleLine(true);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            titleLp.topMargin = dp(4);
            card.addView(title, titleLp);

            int row = i / cols;
            int col = i % cols;
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(row, 1f), GridLayout.spec(col, 1f));
            lp.width = 0;
            lp.height = dp(68);
            lp.setMargins(dp(4), dp(5), dp(4), dp(5));
            card.setLayoutParams(lp);
            card.setOnClickListener(v -> openDiscoverDetail(sc, true));
            recSceneGrid.addView(card, lp);
        }
    }

    private void applyHeroTexts() {
        SceneDef th = DAILY_THEMES[Math.max(0, heroThemeIndex) % DAILY_THEMES.length];
        recHeroTitle.setText(L10n.t(th.title));
        recHeroSub.setText(L10n.t(th.sub));
        if (heroTracks.isEmpty()) {
            recHeroMeta.setText(heroLoading ? L10n.t("正在加载") : "");
        } else {
            recHeroMeta.setText(L10n.fmt("%d 首精选", heroTracks.size()));
        }
    }

    private void loadDiscoverHomeIfNeeded() {
        if (heroTracks.isEmpty() && !heroLoading) loadHeroTracks();
        if (singlesRanking.isEmpty() && !rankingLoaded && !singlesLoading) loadRankingSingles();
        if (mixTracks.isEmpty() && !mixLoading) loadDiscoverMixes();
        if (mixGridTracks.isEmpty() && !mixGridLoading) loadMoreDiscoverMixGrid();
    }

    private boolean enqueueDiscoverTask(Runnable task) {
        if (isFinishing() || task == null) return false;
        synchronized (discoverNetQueue) {
            if (discoverNetQueue.size() >= 8) return false;
            discoverNetQueue.offerLast(task);
        }
        pumpDiscoverQueue();
        return true;
    }

    private void pumpDiscoverQueue() {
        Runnable next;
        synchronized (discoverNetQueue) {
            if (discoverNetBusy || discoverNetQueue.isEmpty() || isFinishing()) return;
            long waitMs = 480L - (System.currentTimeMillis() - discoverLastFinishAt);
            if (waitMs > 0L) {
                discoverHandler.removeCallbacks(discoverPumpRunnable);
                discoverHandler.postDelayed(discoverPumpRunnable, waitMs);
                return;
            }
            next = discoverNetQueue.pollFirst();
            discoverNetBusy = true;
        }
        try {
            next.run();
        } catch (Throwable t) {
            finishDiscoverTask();
        }
    }

    private void finishDiscoverTask() {
        synchronized (discoverNetQueue) {
            discoverNetBusy = false;
            discoverLastFinishAt = System.currentTimeMillis();
        }
        discoverHandler.removeCallbacks(discoverPumpRunnable);
        discoverHandler.postDelayed(discoverPumpRunnable, 80L);
    }

    private void loadHeroTracks() {
        if (heroLoading || api == null) return;
        heroLoading = true;
        final int seq = ++heroReqSeq;
        final SceneDef th = DAILY_THEMES[Math.max(0, heroThemeIndex) % DAILY_THEMES.length];
        applyHeroTexts();

        boolean enqHero = enqueueDiscoverTask(() -> api.searchRecommendationAsync(th.query, 1, new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                finishDiscoverTask();
                heroLoading = false;
                if (isFinishing() || seq != heroReqSeq) return;
                heroTracks.clear();
                if (result != null && result.tracks != null) {
                    for (Track t : result.tracks) {
                        if (heroTracks.size() >= 20) break;
                        if (t != null && t.bvid != null && !t.bvid.isEmpty()) heroTracks.add(t);
                    }
                }
                if (!heroTracks.isEmpty()) {
                    Glide.with(recHeroCover).load(heroTracks.get(0).cover)
                            .placeholder(R.drawable.bg_cover_placeholder)
                            .error(R.drawable.bg_cover_placeholder)
                            .centerCrop().into(recHeroCover);
                }
                applyHeroTexts();
                if (heroTracks.isEmpty()) recHeroMeta.setText(L10n.t("点播放重试"));
            }

            @Override
            public void onError(String message) {
                finishDiscoverTask();
                heroLoading = false;
                if (isFinishing() || seq != heroReqSeq) return;
                recHeroMeta.setText(L10n.t("点播放重试"));
            }
        }));
        if (!enqHero) {
            heroLoading = false;
            applyHeroTexts();
        }
    }

    // Shared by Music idle list and the Recommend "B站音乐热榜" strip.
    private void loadRankingSingles() {
        if (singlesLoading || api == null) return;
        singlesLoading = true;
        final int seq = ++rankingReqSeq;
        recRankSub.setText(L10n.t("正在读取 B 站音乐区实时热度…"));

        api.rankingAsync(new BiliApi.Callback<List<Track>>() {
            @Override
            public void onSuccess(List<Track> result) {
                singlesLoading = false;
                if (isFinishing() || seq != rankingReqSeq) return;
                rankingLoaded = true;
                singlesRanking.clear();
                if (result != null) singlesRanking.addAll(result);

                rankTracks.clear();
                rankTracks.addAll(singlesRanking);
                recRankAdapter.setItems(rankTopPreview());
                recRankAdapter.setPlayback(currentPlayingBvid());
                recRankSub.setText(singlesRanking.isEmpty()
                        ? L10n.t("榜单暂时为空，点右侧重试")
                        : L10n.fmt("已收录 %d 首 · 按热度排序", rankTracks.size()));

                if (currentTab == TAB_SINGLES && musicSegment == MUSIC_SEG_SINGLES
                        && currentQuery.isEmpty() && !searchLoading) {
                    showIdleState();
                }
            }

            @Override
            public void onError(String message) {
                singlesLoading = false;
                if (isFinishing() || seq != rankingReqSeq) return;
                recRankSub.setText(L10n.t("榜单加载失败 · 点右侧重试"));
            }
        });
    }

    private List<Track> rankTopPreview() {
        if (rankTracks.size() <= 12) return new ArrayList<>(rankTracks);
        return new ArrayList<>(rankTracks.subList(0, 12));
    }

    private String currentPlayingBvid() {
        Track cur = playback != null ? playback.current() : null;
        return (cur != null && !cur.isLocal() && cur.bvid != null) ? cur.bvid : "";
    }

    private void loadDiscoverMixes() {
        if (mixLoading || api == null) return;
        mixLoading = true;
        boolean enqStrip = enqueueDiscoverTask(() -> api.searchCompilationsAsync("歌曲合集 歌单", 1, new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                finishDiscoverTask();
                mixLoading = false;
                if (isFinishing()) return;
                mixTracks.clear();
                Set<String> gridSeen = new HashSet<>();
                for (Track g : mixGridTracks) if (g != null) gridSeen.add(g.bvid);
                if (result != null && result.tracks != null) {
                    for (Track t : result.tracks) {
                        if (mixTracks.size() >= 15) break;
                        if (t == null || t.bvid == null || t.bvid.isEmpty() || gridSeen.contains(t.bvid)) continue;
                        if (t.durationSeconds > 0 && t.durationSeconds < 90) continue;
                        mixTracks.add(t);
                    }
                }
                recMixAdapter.setItems(mixTracks);
                recMixAdapter.setPlayback(currentPlayingBvid());
                recMixStrip.post(() -> prefetchVisibleTracks(recMixAdapter, recMixStrip, mixTracks));
            }

            @Override
            public void onError(String message) {
                finishDiscoverTask();
                mixLoading = false;
            }
        }));
        if (!enqStrip) mixLoading = false;
    }

    private void loadMoreDiscoverMixGrid() {
        if (mixGridLoading || !mixGridHasMore || api == null) return;
        mixGridLoading = true;
        if (mixGridPage < 2) mixGridPage = 2; // page 1 belongs to the top compilation strip
        final int page = mixGridPage;
        recMixGridFooter.setText(L10n.t("正在加载") + "…");

        boolean enqGrid = enqueueDiscoverTask(() -> api.searchCompilationsAsync("歌曲合集 歌单", page, new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                finishDiscoverTask();
                mixGridLoading = false;
                if (isFinishing()) return;
                List<Track> incoming = result != null ? result.tracks : null;
                Set<String> seen = new HashSet<>();
                for (Track t : mixGridTracks) if (t != null) seen.add(t.bvid);
                for (Track t : mixTracks) if (t != null) seen.add(t.bvid);

                List<Track> added = new ArrayList<>();
                if (incoming != null) {
                    for (Track t : incoming) {
                        if (t == null || t.bvid == null || t.bvid.isEmpty() || seen.contains(t.bvid)) continue;
                        if (t.durationSeconds > 0 && t.durationSeconds < 90) continue;
                        seen.add(t.bvid);
                        added.add(t);
                    }
                }
                mixGridTracks.addAll(added);
                recMixGridAdapter.appendItems(added);
                mixGridPage = page + 1;
                mixGridHasMore = result != null && result.hasMore && page < 12;
                recMixGridFooter.setText(L10n.t(mixGridHasMore ? "上滑加载更多" : "已加载全部精选"));
            }

            @Override
            public void onError(String message) {
                finishDiscoverTask();
                mixGridLoading = false;
                if (isFinishing()) return;
                mixGridHasMore = true; // allow manual retry via footer tap or next scroll
                recMixGridFooter.setText(L10n.t("加载失败，点这里重试"));
            }
        }));
        if (!enqGrid) {
            mixGridLoading = false;
            recMixGridFooter.setText(L10n.t("上滑加载更多"));
        }
    }

    private void openDiscoverDetail(SceneDef sc, boolean fromScene) {
        if (sc == null) return;
        if (recommendSearchExpanded) collapseRecommendSearch();
        hideKeyboard();

        recDetailVisible = true;
        recDetailQuery = sc.query;
        recDetailHeading.setText(L10n.t(sc.title));
        recDetailSubheading.setText(L10n.t(sc.tag) + " · " + L10n.t("B站音乐精选"));

        float d = getResources().getDisplayMetrics().density;
        recDetailBanner.setBackground(DiscoverAdapters.gradient(sc.startColor, sc.endColor, 22f * d));
        recDetailArt.setBackground(DiscoverAdapters.gradient(0x42FFFFFF, 0x18000000, 16f * d));
        recDetailSymbol.setText(L10n.t(sc.symbol));
        recDetailSymbol.setTextSize(sc.symbol.length() >= 5 ? 16f : 21f);
        recDetailTag.setText(L10n.t(sc.tag));
        recDetailTitle.setText(L10n.t(sc.title));
        recDetailDesc.setText(L10n.t(sc.sub));
        recDetailCount.setText("");

        android.graphics.drawable.GradientDrawable pillBg = new android.graphics.drawable.GradientDrawable();
        pillBg.setCornerRadius(99f * d);
        pillBg.setColor(0xFFFFFFFF);
        recDetailPlayAll.setBackground(pillBg);
        recDetailPlayAll.setTextColor(0xFF1F2937);

        recDetailTracks.clear();
        recDetailAdapter.setItems(recDetailTracks);
        recDetailHasMore = true;
        recDetailPageNum = 1;
        recDetailAutoFills = 0;

        recDetailPage.setVisibility(View.VISIBLE);
        recDetailPage.animate().cancel();
        recDetailPage.setAlpha(0f);
        recDetailPage.animate().alpha(1f).setDuration(200).start();

        loadDiscoverDetailPage(1, false);
    }

    private void closeDiscoverDetail() {
        recDetailVisible = false;
        recDetailReqSeq++;
        recDetailLoadingNow = false;
        recDetailPage.animate().cancel();
        recDetailPage.setVisibility(View.GONE);
    }

    private void loadDiscoverDetailPage(int page, boolean append) {
        if (recDetailLoadingNow || api == null || recDetailQuery.isEmpty()) return;
        recDetailLoadingNow = true;
        final int seq = append ? recDetailReqSeq : ++recDetailReqSeq;
        final int wantPage = page;

        if (!append) {
            recDetailTracks.clear();
            recDetailAdapter.setItems(recDetailTracks);
            recDetailLoading.setVisibility(View.VISIBLE);
            recDetailEmpty.setVisibility(View.GONE);
            recDetailCount.setText(L10n.t("正在加载"));
        } else {
            recDetailAdapter.setFooterState(TrackAdapter.FOOTER_LOADING);
        }

        final String queryForReq = recDetailQuery;
        boolean enqDet = enqueueDiscoverTask(() -> api.searchRecommendationAsync(queryForReq, wantPage, new BiliApi.Callback<BiliApi.SearchResult>() {
            @Override
            public void onSuccess(BiliApi.SearchResult result) {
                finishDiscoverTask();
                recDetailLoadingNow = false;
                if (isFinishing() || seq != recDetailReqSeq || !recDetailVisible) return;

                if (!append) recDetailTracks.clear();
                List<Track> incoming = result != null ? result.tracks : null;
                if (incoming != null) {
                    Set<String> seen = new HashSet<>();
                    for (Track t : recDetailTracks) if (t != null) seen.add(t.bvid + "#" + t.page);
                    for (Track t : incoming) {
                        if (t == null || t.bvid == null) continue;
                        String k = t.bvid + "#" + t.page;
                        if (seen.add(k)) recDetailTracks.add(t);
                    }
                }
                recDetailPageNum = wantPage;
                recDetailHasMore = result != null && result.hasMore && !recDetailTracks.isEmpty();
                recDetailAdapter.setItems(recDetailTracks);
                recDetailAdapter.setFooterState(recDetailHasMore ? TrackAdapter.FOOTER_IDLE : TrackAdapter.FOOTER_END);
                recDetailLoading.setVisibility(View.GONE);
                recDetailCount.setText(L10n.fmt("%d 首精选", recDetailTracks.size()));

                if (recDetailTracks.isEmpty()) {
                    recDetailEmptyTitle.setText(L10n.t("暂时没有歌曲"));
                    recDetailEmptySub.setText(L10n.t("网络开小差了，稍后再试一次"));
                    recDetailEmpty.setVisibility(View.VISIBLE);
                } else {
                    recDetailEmpty.setVisibility(View.GONE);
                    recDetailList.post(() -> prefetchVisibleTracks(recDetailAdapter, recDetailList, recDetailTracks));
                    if (!append && recDetailTracks.size() < 12 && recDetailHasMore && recDetailAutoFills < 1) {
                        recDetailAutoFills++;
                        recDetailList.postDelayed(() -> {
                            if (recDetailVisible && !recDetailLoadingNow) {
                                loadDiscoverDetailPage(recDetailPageNum + 1, true);
                            }
                        }, 320L);
                    }
                }
                updatePlaybackUi();
            }

            @Override
            public void onError(String message) {
                finishDiscoverTask();
                recDetailLoadingNow = false;
                if (isFinishing() || seq != recDetailReqSeq || !recDetailVisible) return;
                recDetailLoading.setVisibility(View.GONE);
                recDetailAdapter.setFooterState(TrackAdapter.FOOTER_IDLE);
                recDetailCount.setText(L10n.t("点播放重试"));
                if (recDetailTracks.isEmpty()) {
                    recDetailEmptyTitle.setText(L10n.t("歌单加载失败"));
                    recDetailEmptySub.setText(message == null || message.isEmpty()
                            ? L10n.t("网络开小差了，稍后再试一次") : message);
                    recDetailEmpty.setVisibility(View.VISIBLE);
                }
            }
        }));
        if (!enqDet) {
            recDetailLoadingNow = false;
            recDetailLoading.setVisibility(View.GONE);
            recDetailAdapter.setFooterState(TrackAdapter.FOOTER_IDLE);
        }
    }

    // ---------------------------------------------------------------------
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
        initSearchMorph(recommendSearchToggle, recommendSearchToggleIcon, recommendSearchInner, recommendHeaderBrand);
        initSearchMorph(singlesSearchToggle, singlesSearchToggleIcon, singlesSearchInner, singlesHeaderBrand);
        initSearchMorph(collectionsSearchToggle, collectionsSearchToggleIcon, collectionsSearchInner, collectionsHeaderBrand);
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
        recommendSearchToggle.setOnClickListener(v -> {
            if (!recommendSearchExpanded) toggleRecommendSearch();
        });
        recommendSearchToggleIcon.setOnClickListener(v -> toggleRecommendSearch());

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
        collectionsSearchToggle.setOnClickListener(v -> {
            if (!collectionsSearchExpanded) toggleCollectionsSearch();
        });
        collectionsSearchToggleIcon.setOnClickListener(v -> toggleCollectionsSearch());

        singlesSearchToggle.setOnClickListener(v -> {
            if (!singlesSearchExpanded) toggleSinglesSearch();
        });
        singlesSearchToggleIcon.setOnClickListener(v -> toggleSinglesSearch());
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
            refreshCollectionsView();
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
        // The right-end morph icon acts as the single close (x) button; keep inline clear hidden to avoid twin 'x' icons.
        clear.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------------
    // 1.1.1: in-place circle -> rounded-rect search morph
    // ---------------------------------------------------------------------

    private void initSearchMorph(final View toggle, ImageView icon, View inner, View brand) {
        if (toggle == null || icon == null || inner == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        toggle.setBackground(bg);
        toggle.setTag(R.id.search_morph_bg, bg);
        final float[] radius = {dp(21)};
        toggle.setTag(R.id.search_morph_radius, radius);
        toggle.setClipToOutline(true);
        toggle.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                float r = radius[0];
                int w = view.getWidth();
                int h = view.getHeight();
                outline.setRoundRect(0, 0, w, h, Math.min(r, Math.min(w, h) / 2f));
            }
        });
        icon.setImageTintList(null);
        applySearchMorphFrame(toggle, icon, inner, brand, 0f, true);
    }

    private boolean morphIsRunning(View toggle) {
        return toggle != null && toggle.getTag(R.id.search_morph_anim) instanceof Animator;
    }

    private int morphTargetWidth(View toggle) {
        ViewGroup parent = (ViewGroup) toggle.getParent();
        int parentW = parent != null ? parent.getWidth() : 0;
        if (parentW <= 0) {
            parentW = getResources().getDisplayMetrics().widthPixels - dp(40);
        }
        return Math.max(dp(220), Math.min(parentW, dp(480)));
    }

    /**
     * Expands the original 42dp circle leftwards into a rounded rectangle, right edge pinned.
     * Inner content is pre-sized to the expanded width and anchored right so it never reflows:
     * the expanding rounded outline simply reveals it from right to left.
     */
    private void morphSearch(final View toggle, final ImageView icon, final View inner, final View brand,
                             final EditText input, final boolean expand, final boolean animate,
                             final Runnable onEnd) {
        if (toggle == null || icon == null || inner == null || input == null) return;
        final Runnable end = onEnd != null ? onEnd : () -> {
        };
        Object running = toggle.getTag(R.id.search_morph_anim);
        if (running instanceof Animator) ((Animator) running).cancel();
        toggle.setTag(R.id.search_morph_anim, null);

        final int collapsedW = dp(42);
        final int targetW = morphTargetWidth(toggle);
        ViewGroup.LayoutParams ilp = inner.getLayoutParams();
        if (ilp.width != targetW) {
            ilp.width = targetW;
            inner.setLayoutParams(ilp);
        }
        int curW = toggle.getLayoutParams().width > 0 ? toggle.getLayoutParams().width : collapsedW;
        float curFrac = Math.max(0f, Math.min(1f,
                (curW - collapsedW) / (float) Math.max(1, targetW - collapsedW)));
        final float fromFrac = curFrac;
        final float toFrac = expand ? 1f : 0f;

        if (!animate || Math.abs(toFrac - fromFrac) < 0.002f) {
            applySearchMorphFrame(toggle, icon, inner, brand, toFrac, toFrac <= 0f);
            end.run();
            return;
        }

        if (expand) {
            inner.setVisibility(View.VISIBLE);
        }
        long duration = (long) (SEARCH_MORPH_DURATION_MS * Math.abs(toFrac - fromFrac));
        duration = Math.max(150L, Math.min(SEARCH_MORPH_DURATION_MS, duration));
        ValueAnimator va = ValueAnimator.ofFloat(fromFrac, toFrac);
        va.setDuration(duration);
        va.setInterpolator(new PathInterpolator(0.22f, 0.85f, 0.25f, 1f));
        va.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            applySearchMorphFrame(toggle, icon, inner, brand, f, !expand && f <= 0.002f);
        });
        toggle.setTag(R.id.search_morph_anim, va);
        va.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (toggle.getTag(R.id.search_morph_anim) == animation) {
                    toggle.setTag(R.id.search_morph_anim, null);
                }
                if (canceled) return;
                applySearchMorphFrame(toggle, icon, inner, brand, toFrac, toFrac <= 0f);
                end.run();
            }
        });
        va.start();
    }

    private void applySearchMorphFrame(View toggle, ImageView icon, View inner, View brand,
                                       float f, boolean innerHidden) {
        int targetW = morphTargetWidth(toggle);
        ViewGroup.LayoutParams ilp = inner.getLayoutParams();
        if (ilp.width != targetW) {
            ilp.width = targetW;
            inner.setLayoutParams(ilp);
        }
        int collapsedW = dp(42);
        int w = Math.round(collapsedW + (targetW - collapsedW) * f);
        int h = Math.round(dp(42) + dp(2) * f);
        ViewGroup.LayoutParams lp = toggle.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            toggle.setLayoutParams(lp);
        }
        float radius = dp(21) + (dp(14) - dp(21)) * f;
        Object rObj = toggle.getTag(R.id.search_morph_radius);
        if (rObj instanceof float[]) {
            ((float[]) rObj)[0] = radius;
        }
        Object bgObj = toggle.getTag(R.id.search_morph_bg);
        ArgbEvaluator eval = new ArgbEvaluator();
        if (bgObj instanceof GradientDrawable) {
            GradientDrawable bg = (GradientDrawable) bgObj;
            int fill = (int) eval.evaluate(f, ContextCompat.getColor(this, R.color.glass_fill),
                    ContextCompat.getColor(this, R.color.pill_fill));
            int stroke = (int) eval.evaluate(f, ContextCompat.getColor(this, R.color.glass_stroke_soft),
                    ContextCompat.getColor(this, R.color.glass_stroke));
            bg.setCornerRadius(radius);
            bg.setColor(fill);
            bg.setStroke(dp(1), stroke);
        }
        toggle.setClipToOutline(true);
        toggle.invalidateOutline();

        inner.setVisibility(innerHidden ? View.GONE : View.VISIBLE);
        float innerAlpha = Math.max(0f, Math.min(1f, (f - 0.18f) / 0.52f));
        inner.setAlpha(innerAlpha);

        if (brand != null) {
            float brandAlpha = 1f - Math.max(0f, Math.min(1f, f / 0.4f));
            brand.setAlpha(brandAlpha);
            brand.setTranslationX(-dp(12) * f);
        }

        int iconColor = (int) eval.evaluate(f, ContextCompat.getColor(this, R.color.accent),
                ContextCompat.getColor(this, R.color.text_primary));
        icon.setColorFilter(iconColor);
        if (f < 0.5f) {
            float p = f / 0.5f;
            if (!Boolean.FALSE.equals(icon.getTag(R.id.search_morph_icon_state))) {
                icon.setImageResource(R.drawable.ic_search);
                icon.setTag(R.id.search_morph_icon_state, Boolean.FALSE);
            }
            float sc = 1f - 0.5f * p;
            icon.setScaleX(sc);
            icon.setScaleY(sc);
            icon.setAlpha(1f - p);
            icon.setRotation(-40f * p);
        } else {
            float p = (f - 0.5f) / 0.5f;
            if (!Boolean.TRUE.equals(icon.getTag(R.id.search_morph_icon_state))) {
                icon.setImageResource(R.drawable.ic_close);
                icon.setTag(R.id.search_morph_icon_state, Boolean.TRUE);
            }
            float eased = (float) (1 - Math.pow(1 - p, 2));
            float sc = 0.5f + 0.5f * eased;
            icon.setScaleX(sc);
            icon.setScaleY(sc);
            icon.setAlpha(p);
            icon.setRotation(40f * (1f - p));
        }
    }

    private void focusSearchInput(final EditText input) {
        input.postDelayed(() -> {
            if (isFinishing() || !input.isShown()) return;
            input.requestFocus();
            showKeyboard(input);
        }, 60);
    }

    private void toggleRecommendSearch() {
        if (recommendSearchExpanded) {
            collapseRecommendSearch();
            return;
        }
        recommendSearchExpanded = true;
        morphSearch(recommendSearchToggle, recommendSearchToggleIcon, recommendSearchInner,
                recommendHeaderBrand, recommendSearchInput, true, true, () -> {
                    if (recommendSearchExpanded && !isFinishing()) focusSearchInput(recommendSearchInput);
                });
    }

    private void collapseRecommendSearch() {
        collapseRecommendSearch(true);
    }

    private void collapseRecommendSearch(boolean animate) {
        boolean wasExpanded = recommendSearchExpanded;
        recommendSearchExpanded = false;
        if (!wasExpanded && !morphIsRunning(recommendSearchToggle)) return;
        hideKeyboard();
        recommendSearchInput.clearFocus();
        morphSearch(recommendSearchToggle, recommendSearchToggleIcon, recommendSearchInner,
                recommendHeaderBrand, recommendSearchInput, false, animate && wasExpanded, null);
    }

    private void submitRecommendSearch() {
        String q = recommendSearchInput.getText() == null ? "" : recommendSearchInput.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, L10n.t("先输入歌曲、歌手或 UP 主名字"), Toast.LENGTH_SHORT).show();
            recommendSearchInput.requestFocus();
            showKeyboard(recommendSearchInput);
            return;
        }
        collapseRecommendSearch(false);
        hideKeyboard();
        launchSearch(q);
    }

    private void toggleCollectionsSearch() {
        if (collectionsSearchExpanded) {
            collapseCollectionsSearch();
            return;
        }
        collectionsSearchExpanded = true;
        morphSearch(collectionsSearchToggle, collectionsSearchToggleIcon, collectionsSearchInner,
                collectionsHeaderBrand, collectionsSearchInput, true, true, () -> {
                    if (collectionsSearchExpanded && !isFinishing()) focusSearchInput(collectionsSearchInput);
                });
    }

    private void collapseCollectionsSearch() {
        collapseCollectionsSearch(true);
    }

    private void collapseCollectionsSearch(boolean animate) {
        boolean wasExpanded = collectionsSearchExpanded;
        collectionsSearchExpanded = false;
        if (!wasExpanded && !morphIsRunning(collectionsSearchToggle)) return;
        hideKeyboard();
        collectionsSearchInput.clearFocus();
        morphSearch(collectionsSearchToggle, collectionsSearchToggleIcon, collectionsSearchInner,
                collectionsHeaderBrand, collectionsSearchInput, false, animate && wasExpanded, null);
    }

    private void submitCollectionsSearch() {
        String q = collectionsSearchInput.getText() == null ? "" : collectionsSearchInput.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, L10n.t("先输入歌曲、歌手或 UP 主名字"), Toast.LENGTH_SHORT).show();
            collectionsSearchInput.requestFocus();
            showKeyboard(collectionsSearchInput);
            return;
        }
        collapseCollectionsSearch(false);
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
        boolean animate = currentTab == TAB_SINGLES && musicPage != null
                && musicPage.getVisibility() == View.VISIBLE && searchPage.getVisibility() == View.VISIBLE;
        singlesSearchExpanded = true;
        morphSearch(singlesSearchToggle, singlesSearchToggleIcon, singlesSearchInner,
                singlesHeaderBrand, searchInput, true, animate, () -> {
                    if (singlesSearchExpanded && focusInput && !isFinishing()) {
                        focusSearchInput(searchInput);
                    }
                });
    }

    private void collapseSinglesSearch() {
        boolean wasExpanded = singlesSearchExpanded;
        singlesSearchExpanded = false;
        if (!wasExpanded && !morphIsRunning(singlesSearchToggle)) return;
        hideKeyboard();
        searchInput.clearFocus();
        morphSearch(singlesSearchToggle, singlesSearchToggleIcon, singlesSearchInner,
                singlesHeaderBrand, searchInput, false, wasExpanded, null);
    }

    /** Used by Recommend/Collections search: song results always open on the Singles tab. */
    private void launchSearch(String keyword) {
        if (keyword == null) return;
        final String kw = keyword.trim();
        if (kw.isEmpty()) return;
        collapseRecommendSearch(false);
        collapseCollectionsSearch(false);
        musicSegment = MUSIC_SEG_SINGLES;
        switchTab(TAB_SINGLES);
        applyMusicSegmentUi();
        searchInput.setText(kw);
        searchInput.setSelection(kw.length());
        expandSinglesSearch(false);
        searchInput.clearFocus();
        recommendSearchInput.clearFocus();
        collectionsSearchInput.clearFocus();
        performSearch(kw, false);
        refreshCollectionsView();
        singlesSearchToggle.postDelayed(new Runnable() {
            @Override
            public void run() {
                searchInput.clearFocus();
                hideKeyboard();
            }
        }, 220);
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
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.rightMargin = dp(8);
        lp.bottomMargin = 0;
        lp.gravity = Gravity.CENTER_VERTICAL;
        chip.setLayoutParams(lp);
        chip.setMinWidth(dp(52));
        if (history) {
            chip.setBackgroundResource(R.drawable.bg_chip_history);
        } else {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(18));
            bg.setColor(ContextCompat.getColor(this, R.color.glass_fill));
            bg.setStroke(dp(1), ContextCompat.getColor(this, R.color.glass_stroke_soft));
            chip.setBackground(bg);
            chip.setTag(R.id.chip_bg_drawable, bg);
            chip.setTag(R.id.chip_color_cache, new int[]{
                    ContextCompat.getColor(this, R.color.glass_fill),
                    ContextCompat.getColor(this, R.color.glass_stroke_soft),
                    ContextCompat.getColor(this, R.color.chip_text)
            });
        }
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(15), 0, dp(15), 0);
        chip.setText(text);
        chip.setTextColor(ContextCompat.getColor(this, history ? R.color.accent_text : R.color.chip_text));
        chip.setTextSize(13);
        chip.setSingleLine(true);
        chip.setClickable(true);
        chip.setFocusable(true);
        attachChipPressFeedback(chip);
        return chip;
    }

    /** Subtle press scale feedback that never consumes touch events (horizontal scroll stays smooth). */
    private void attachChipPressFeedback(final TextView chip) {
        chip.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().cancel();
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90)
                            .setInterpolator(new DecelerateInterpolator()).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f).setDuration(230)
                            .setInterpolator(new OvershootInterpolator(2f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private void popChip(TextView chip) {
        if (chip == null) return;
        chip.animate().cancel();
        chip.setScaleX(0.94f);
        chip.setScaleY(0.94f);
        chip.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2.4f)).start();
    }

    /** Smoothly crossfades fill, stroke and text colors when a chip's selection state changes. */
    private void animateChipSelected(final TextView chip, boolean selected, boolean animate) {
        Object running = chip.getTag(R.id.chip_color_anim);
        if (running instanceof Animator) ((Animator) running).cancel();

        final int fillTo = ContextCompat.getColor(this, selected ? R.color.chip_active_fill : R.color.glass_fill);
        final int strokeTo = ContextCompat.getColor(this, selected ? R.color.chip_active_stroke : R.color.glass_stroke_soft);
        final int textTo = ContextCompat.getColor(this, selected ? R.color.accent_text : R.color.chip_text);

        int fillFrom = fillTo;
        int strokeFrom = strokeTo;
        int[] cached = chip.getTag(R.id.chip_color_cache) instanceof int[]
                ? (int[]) chip.getTag(R.id.chip_color_cache) : null;
        if (cached != null && cached.length == 3) {
            fillFrom = cached[0];
            strokeFrom = cached[1];
        }
        final int textFrom = chip.getCurrentTextColor();
        final int[] finalFrom = {fillFrom, strokeFrom};
        final int[] outColors = {fillTo, strokeTo, textTo};

        if (!animate || (fillFrom == fillTo && strokeFrom == strokeTo && textFrom == textTo)) {
            applyChipColors(chip, outColors);
            chip.setTag(R.id.chip_color_cache, new int[]{fillTo, strokeTo, textTo});
            return;
        }
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(200);
        va.setInterpolator(new PathInterpolator(0.2f, 0.85f, 0.25f, 1f));
        va.addUpdateListener(a -> {
            float p = (Float) a.getAnimatedValue();
            ArgbEvaluator eval = new ArgbEvaluator();
            outColors[0] = (int) eval.evaluate(p, finalFrom[0], fillTo);
            outColors[1] = (int) eval.evaluate(p, finalFrom[1], strokeTo);
            outColors[2] = (int) eval.evaluate(p, textFrom, textTo);
            applyChipColors(chip, outColors);
            chip.setTag(R.id.chip_color_cache, new int[]{outColors[0], outColors[1], outColors[2]});
        });
        chip.setTag(R.id.chip_color_anim, va);
        va.start();
    }

    private void applyChipColors(TextView chip, int[] colors) {
        Object bgObj = chip.getTag(R.id.chip_bg_drawable);
        if (bgObj instanceof GradientDrawable) {
            GradientDrawable bg = (GradientDrawable) bgObj;
            bg.setColor(colors[0]);
            bg.setStroke(dp(1), colors[1]);
        }
        chip.setTextColor(colors[2]);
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
            musicSegment = MUSIC_SEG_SINGLES;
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

        if (tab != TAB_RECOMMEND) collapseRecommendSearch(false);

        View visiblePage = tabView(tab);
        View oldVisiblePage = tabView(oldTab);

        if (fadingOutPage != null) {
            View out = fadingOutPage;
            fadingOutPage = null;
            out.animate().cancel();
            if (out != visiblePage) out.setVisibility(View.GONE);
            resetPageTransform(out);
        }

        View[] pages = {musicPage, singlesPage, downloadsPage, settingsPage};
        for (View page : pages) {
            if (page == null || page == visiblePage) continue;
            page.animate().cancel();
            page.setVisibility(View.GONE);
            resetPageTransform(page);
        }

        visiblePage.animate().cancel();
        visiblePage.setVisibility(View.VISIBLE);
        if (changed && oldVisiblePage != null && oldVisiblePage != visiblePage) {
            animateTabTransition(visiblePage, oldVisiblePage, tab > oldTab ? 1 : -1);
        } else {
            resetPageTransform(visiblePage);
        }
        navApplied = true;

        LiquidNavView.styleTab(navRecommend, navRecommendIcon, navRecommendText, tab == TAB_RECOMMEND);
        LiquidNavView.styleTab(navSingles, navSinglesIcon, navSinglesText, tab == TAB_SINGLES);
        LiquidNavView.styleTab(navDownloads, navDownloadsIcon, navDownloadsText, tab == TAB_DOWNLOADS);
        LiquidNavView.styleTab(navSettings, navSettingsIcon, navSettingsText, tab == TAB_SETTINGS);

        hideKeyboard();

        if (tab == TAB_RECOMMEND) {
            loadDiscoverHomeIfNeeded();
            if (recRankAdapter != null) recRankAdapter.setPlayback(currentPlayingBvid());
        }
        if (tab == TAB_SINGLES) {
            applyMusicSegmentUi();
            if (musicSegment == MUSIC_SEG_SINGLES) {
                if (currentQuery.isEmpty()) {
                    showIdleState();
                    if (singlesRanking.isEmpty() && !rankingLoaded && !singlesLoading) {
                        loadRankingSingles();
                    }
                } else {
                    updateSearchResultUi();
                }
            } else if (!collectionDetailVisible) {
                refreshCollectionsView();
            }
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

    private View tabView(int tab) {
        return tab == TAB_RECOMMEND ? singlesPage
                : tab == TAB_SINGLES ? musicPage
                : tab == TAB_DOWNLOADS ? downloadsPage : settingsPage;
    }

    private void resetPageTransform(View page) {
        page.setAlpha(1f);
        page.setTranslationY(0f);
        page.setScaleX(1f);
        page.setScaleY(1f);
    }

    /** 1.1.1: true crossfade + directional slide; safe under rapid tab taps. */
    private void animateTabTransition(final View inPage, final View outPage, int direction) {
        inPage.animate().cancel();
        outPage.animate().cancel();
        inPage.setAlpha(0f);
        inPage.setTranslationY(dp(14) * direction);
        fadingOutPage = outPage;
        outPage.animate()
                .alpha(0f)
                .translationY(-dp(10) * direction)
                .setDuration(170)
                .setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f))
                .withEndAction(() -> {
                    if (fadingOutPage == outPage) fadingOutPage = null;
                    outPage.setVisibility(View.GONE);
                    resetPageTransform(outPage);
                })
                .start();
        inPage.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(270)
                .setInterpolator(new PathInterpolator(0.2f, 0.85f, 0.25f, 1f))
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
        applyMusicSegmentUi();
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
        searchInput.clearFocus();
        performSearch(q, false);
        refreshCollectionsView();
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
    private void prefetchVisibleTracks(RecyclerView.Adapter<?> adapter, RecyclerView rv, List<Track> list) {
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
        String curBvid = currentPlayingBvid();
        if (recRankAdapter != null) recRankAdapter.setPlayback(curBvid);
        if (recMixAdapter != null) recMixAdapter.setPlayback(curBvid);
        if (recMixGridAdapter != null) recMixGridAdapter.setPlayback(curBvid);
        if (recDetailAdapter != null) recDetailAdapter.setPlayback(playingKey, playing);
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
        if (currentTab == TAB_RECOMMEND && recDetailVisible) {
            closeDiscoverDetail();
            return;
        }
        if (currentTab == TAB_SINGLES && collectionDetailVisible) {
            showCollectionsHome();
            return;
        }
        if (currentTab == TAB_RECOMMEND && recommendSearchExpanded) {
            collapseRecommendSearch();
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
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        View focus = getCurrentFocus();
        if (focus != null) {
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }
        // Even if focus was already cleared, IME may still be bound to the previous input connection.
        View anchor = bottomNav != null ? bottomNav : getWindow().getDecorView();
        if (imm != null) {
            if (anchor != null && anchor.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(anchor.getWindowToken(), 0);
            }
            if (recommendSearchInput != null && recommendSearchInput.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(recommendSearchInput.getWindowToken(), 0);
            }
            if (collectionsSearchInput != null && collectionsSearchInput.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(collectionsSearchInput.getWindowToken(), 0);
            }
        }
        try {
            androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                    .hide(androidx.core.view.WindowInsetsCompat.Type.ime());
        } catch (Throwable ignored) {
        }
    }
}