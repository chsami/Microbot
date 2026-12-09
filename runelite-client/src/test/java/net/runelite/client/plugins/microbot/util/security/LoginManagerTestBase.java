package net.runelite.client.plugins.microbot.util.security;

import com.google.inject.Injector;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.ScriptPauseController;
import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.plugins.microbot.util.keyboard.Rs2Keyboard;
import net.runelite.client.plugins.microbot.util.mouse.Mouse;
import net.runelite.client.rs.auth.JagexAuthService;
import org.junit.After;
import org.junit.Before;
import org.mockito.MockedStatic;
import static org.mockito.Mockito.*;

/** Shared mocks for LoginManager tests: a client on the login screen, a fake clock, pause and human switches. */
public abstract class LoginManagerTestBase {
    protected final AtomicReference<GameState> gameState = new AtomicReference<>(GameState.LOGIN_SCREEN);
    protected final AtomicInteger loginIndex = new AtomicInteger(2);
    protected final AtomicLong now = new AtomicLong(1_000_000L);
    protected final AtomicInteger enterPresses = new AtomicInteger();
    /** The turn token held at each Enter press; 0 means Enter was pressed without a turn. */
    protected final List<Long> turnAtEnter = new CopyOnWriteArrayList<>();
    protected final AtomicBoolean human = new AtomicBoolean();
    /** The user's pause (ScriptPauseController.isPaused()); Microbot.pauseAllScripts is set directly. */
    protected final AtomicBoolean paused = new AtomicBoolean();
    /** Runs after each Enter press is counted. */
    protected Runnable onEnter = () -> {};
    protected Client client;
    protected Mouse mouse;
    protected ClientThread clientThread;
    protected MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Keyboard> keyboard;
    private MockedStatic<ScriptPauseController> pauseController;
    private MockedStatic<InputArbiter> inputArbiter;

    @Before public void setUpLoginManager() {
        LoginManager.resetForTest();
        LoginManager.nowMillis = now::get;
        LoginManager.pollSleep = now::addAndGet; // loginUntilReady's waits move the fake clock instead of sleeping
        LoginManager.setLastKnownGameState(gameState.get());
        LoginManager.onGameStateEvent(gameState.get());
        LoginLockout.getInstance().recordSuccessfulLogin();

        client = mock(Client.class);
        mouse = mock(Mouse.class);
        when(client.getGameState()).thenAnswer(call -> gameState.get());
        when(client.getLoginIndex()).thenAnswer(call -> loginIndex.get());
        when(client.getCanvasWidth()).thenReturn(804);
        when(client.getWorld()).thenReturn(301);
        clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(call ->
            Optional.ofNullable(((Callable<?>) call.getArgument(0)).call()));
        doAnswer(call -> {
            ((Runnable) call.getArgument(0)).run();
            return null;
        }).when(clientThread).invoke(any(Runnable.class));

        microbot = mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getMouse).thenReturn(mouse);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        Injector injector = mock(Injector.class);
        when(injector.getInstance(JagexAuthService.class)).thenReturn(mock(JagexAuthService.class));
        microbot.when(Microbot::getInjector).thenReturn(injector);
        Microbot.pauseAllScripts.set(false);
        pauseController = mockStatic(ScriptPauseController.class);
        pauseController.when(ScriptPauseController::isPaused).thenAnswer(call -> paused.get());
        inputArbiter = mockStatic(InputArbiter.class);
        inputArbiter.when(InputArbiter::isHuman).thenAnswer(call -> human.get());
        keyboard = mockStatic(Rs2Keyboard.class);
        keyboard.when(() -> Rs2Keyboard.keyPress(KeyEvent.VK_ENTER)).thenAnswer(call -> {
            enterPresses.incrementAndGet();
            turnAtEnter.add(LoginManager.currentTurnToken());
            onEnter.run();
            return null;
        });
    }

    @After public void tearDownLoginManager() {
        Microbot.pauseAllScripts.set(false);
        keyboard.close();
        inputArbiter.close();
        pauseController.close();
        microbot.close();
        LoginManager.resetForTest();
        LoginLockout.getInstance().recordSuccessfulLogin();
    }

    /** Moves the client to {@code state} and delivers its GameStateChanged event. */
    protected void changeGameState(GameState state) {
        gameState.set(state);
        LoginManager.onGameStateEvent(state);
        LoginManager.setLastKnownGameState(state);
    }

    /** Lets the login throttle pass for the next login call. */
    protected void passThrottle() {
        now.addAndGet(2_000L);
    }
}
