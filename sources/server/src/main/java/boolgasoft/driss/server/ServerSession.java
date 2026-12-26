package boolgasoft.driss.server;

import boolgasoft.driss.App;
import boolgasoft.driss.protocol.BaseCommand;
import boolgasoft.driss.protocol.AuthenticationCommand;
import boolgasoft.driss.protocol.AuthenticationCommandResponse;
import boolgasoft.driss.protocol.KeyboardCommand;
import boolgasoft.driss.protocol.MouseButtonCommand;
import boolgasoft.driss.protocol.MouseMoveCommand;
import boolgasoft.driss.protocol.MouseWheelCommand;
import boolgasoft.driss.protocol.CharsetCommand;
import boolgasoft.driss.protocol.CharsetRequestCommand;
import boolgasoft.driss.protocol.CommandConnection;
import boolgasoft.driss.protocol.KeyboardStatusCommand;
import boolgasoft.driss.protocol.OpenPairingCommand;
import boolgasoft.driss.protocol.PairingProofCommand;
import boolgasoft.driss.protocol.PairingRequestCommand;
import boolgasoft.driss.protocol.SocketTransport;
import boolgasoft.driss.pairing.PairingExchange;
import boolgasoft.driss.pairing.ServerSecurity;
import boolgasoft.driss.protocol.ServerUIVisibilityCommand;
import boolgasoft.driss.device.InputSimulator;
import boolgasoft.driss.tools.Environnment;
import boolgasoft.driss.tools.Environnment.OsFamily;
import java.beans.Visibility;

import java.io.IOException;
import java.net.ProtocolException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class ServerSession {
    
    private final CommandConnection mCmdConn;
    /** The server's key and the phones it accepts. */
    private final ServerSecurity mSecurity;
    /** The phone's key, as the TLS handshake proved it. */
    private final String mPhoneFingerprint;
    /** The rank of its connection among those the server accepted. */
    private final long mOrder;
    /** The mouse buttons this phone holds down: released when the session ends. */
    private final HeldButtons mHeldButtons = new HeldButtons();
    /** Looks for a phone gone silent with a button held, while the session lasts; or null. */
    private ScheduledFuture<?> mHeldWatch;
    /** The phone's key is unknown and pairing is open: its pairing, until it is paired. */
    private PairingExchange mPairing;
    
    private boolean mIsAuthenticated;
    /** Read by the layout recheck thread too. */
    private volatile boolean mIsStarted;
    /** Closed by the server: the read that fails then is expected. Set by another thread. */
    private volatile boolean mClosing;
    /** Negotiated at authentication: the highest protocol both sides speak. */
    private int mProtocol;
    /**
     * Generation of the keyboard map in the last character list sent to this client, or
     * -1 if it never asked: then it is never told that the map changed.
     */
    private int mSentGeneration = -1;
    /** Generation already announced as changed, so that it is said only once. */
    private int mAnnouncedGeneration = -1;

    /**
     * After an action that may change the layout (a keystroke with a modifier: Win + Space;
     * a click: under Windows the layout is per window), it is read again a moment later,
     * twice -- Windows changes it asynchronously. One thread for all sessions.
     */
    private static final long[] RECHECK_DELAYS_MS = {150, 600};
    /** How often a session is asked whether its phone went silent with a mouse button held. */
    private static final long HELD_CHECK_MS = 2_000;
    private static final ScheduledExecutorService sRecheck = Executors.newSingleThreadScheduledExecutor(pTask -> {
        Thread lThread = new Thread(pTask, "layout-recheck");
        lThread.setDaemon(true);
        return lThread;
    });

    public ServerSession(CommandConnection commandConnection, ServerSecurity security, String phoneFingerprint,
            long order) {
        mIsAuthenticated = false;
        mIsStarted = false;
        mCmdConn = commandConnection;
        mSecurity = security;
        mPhoneFingerprint = phoneFingerprint;
        mOrder = order;
    }
    
    public void startAsync() {
        if (mIsStarted) {
            throw new IllegalStateException("Already Started");
        }
        mIsStarted = true;
        
        new Thread(() -> {
            BaseCommand lCommand;
            
            try {
                while (true) {
                    
                    //"read" method blocks until input data is available
                    //or end of data is detected
                    lCommand = mCmdConn.read();
                    if (lCommand == null) {
                        break;   // the connection is closed, by either side
                    }

                    //"executeCommand" is not asynchronous so it executes the
                    //commands in the correct order
                    if (!executeCommand(lCommand)) {
                        break;
                    }
                }
            } catch (ProtocolException e) {
                e.printStackTrace();
                App.notifyProtocolProblem();
            } catch (IOException e) {
                // closed by the server (it quits): expected, nothing to say. Lost on the
                // client's side (Wi-Fi, app closed): an ordinary event, one line is enough.
                if (!mClosing) {
                    System.out.println("connection lost: " + e);
                }
            } finally {
                if (mHeldWatch != null) {
                    mHeldWatch.cancel(false);
                }
                this.close();
                mIsStarted = false;
                // again: a command could still be under way when another thread closed
                releaseButtons();
                if (mPairing != null) {
                    mPairing.close();
                }
                if (mIsAuthenticated && (App.getInputSimulator() != null)) {
                    App.getInputSimulator().clientDisconnected();
                }
            }
        }).start();
    }

    private boolean executeCommand(BaseCommand command) {
        boolean lSuccess;
        
        lSuccess = true;
        if (mIsAuthenticated) {
            mHeldButtons.heard(command);
            if (command instanceof MouseMoveCommand lMove) {
                // no move at all: only the sign that the phone is still there (HeldButtons)
                if ((lMove.getX() != 0) || (lMove.getY() != 0)) {
                    App.getInputSimulator().mouseMove(lMove);
                }
            } else if (command instanceof MouseButtonCommand) {
                App.getInputSimulator().mouseButton((MouseButtonCommand)command);
                mHeldButtons.track((MouseButtonCommand)command);
                if (((MouseButtonCommand)command).getState() != MouseButtonCommand.STATE_DOWN) {
                    scheduleRecheck();
                }
            } else if (command instanceof MouseWheelCommand) {
                App.getInputSimulator().mouseWheel((MouseWheelCommand)command);
            } else if (command instanceof KeyboardCommand) {
                App.getInputSimulator().keyboard((KeyboardCommand)command);
                answerKeystroke();
                if (((KeyboardCommand)command).getModifiers() != 0) {
                    scheduleRecheck();
                }
            } else if ((command instanceof CharsetRequestCommand) && (mProtocol >= 3)) {
                sendCharset();
            } else if (command instanceof OpenPairingCommand lOpen) {
                PairingExchange.open(mSecurity, lOpen);
            } else if (command instanceof PairingRequestCommand lRequest) {
                // a known phone whose entry for this computer was made anew: it learns the
                // computer's key again, with a code
                if (mPairing == null) {
                    mPairing = new PairingExchange(mSecurity, mCmdConn, mPhoneFingerprint, true);
                }
                lSuccess = mPairing.request(lRequest) != PairingExchange.Answer.HANG_UP;
            } else if ((mPairing != null) && (command instanceof PairingProofCommand lProof)) {
                lSuccess = mPairing.proof(lProof) != PairingExchange.Answer.HANG_UP;
            } else if (command instanceof ServerUIVisibilityCommand) {
                if (((ServerUIVisibilityCommand)command).getVisibility())
                {
                    App.showMenu();
                } else {
                    App.hideMenu();
                }
            } else {
                lSuccess = false;
            }
        } else if ((command instanceof AuthenticationCommand lAuthenticationCommand) && (mProtocol == 0)) {
            // the session goes on if the phone is known, or may pair
            lSuccess = authenticate(lAuthenticationCommand);
        } else if ((mPairing != null) && (command instanceof PairingRequestCommand lRequest)) {
            lSuccess = mPairing.request(lRequest) != PairingExchange.Answer.HANG_UP;
        } else if ((mPairing != null) && (command instanceof PairingProofCommand lProof)) {
            PairingExchange.Answer lAnswer = mPairing.proof(lProof);
            if (lAnswer == PairingExchange.Answer.PAIRED) {
                mPairing = null;
                accepted();
            }
            lSuccess = lAnswer != PairingExchange.Answer.HANG_UP;
        } else {
            lSuccess = false;
        }
        
        return lSuccess;
    }

    /**
     * The first command, inside TLS: the protocol first (with no protocol in common, nothing
     * else matters, and the phone must be told which side to update), then the phone's key.
     * The password the command still carries (frozen format) is ignored. True when the session
     * goes on: the phone is known, or may pair.
     */
    private boolean authenticate(AuthenticationCommand command) {
        byte lStatus;
        int lProtocol;

        lProtocol = App.VERSION.negotiate(command.getClientVersion());
        if (lProtocol == 0) {
            lStatus = AuthenticationCommandResponse.STATUS_INCOMPATIBLE;
        } else {
            lStatus = mSecurity.statusOf(mPhoneFingerprint);
            mProtocol = lProtocol;
        }
        System.out.println("client " + command.getClientVersion() + " from "
                + ((SocketTransport) mCmdConn.getTransport()).getInetAddress().getHostAddress() + " : "
                + (lStatus == AuthenticationCommandResponse.STATUS_OK ? "known, protocol " + lProtocol
                        : lStatus == AuthenticationCommandResponse.STATUS_NOT_PAIRED ? "unknown key, pairing open"
                        : lStatus == AuthenticationCommandResponse.STATUS_PAIRING_CLOSED ? "unknown key, pairing closed"
                        : "no protocol in common"));
        if (lStatus == AuthenticationCommandResponse.STATUS_NOT_PAIRED) {
            mPairing = new PairingExchange(mSecurity, mCmdConn, mPhoneFingerprint);
        }

        try {
            mCmdConn.write(new AuthenticationCommandResponse(lStatus, App.VERSION
                    , lProtocol, platformOf(Environnment.getOsFamily())));
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
        if (lStatus == AuthenticationCommandResponse.STATUS_OK) {
            accepted();
        }
        return (lStatus == AuthenticationCommandResponse.STATUS_OK)
                || (lStatus == AuthenticationCommandResponse.STATUS_NOT_PAIRED);
    }

    /** The phone is known (or has just paired): it drives the computer. */
    private void accepted() {
        mIsAuthenticated = true;
        mHeldWatch = sRecheck.scheduleWithFixedDelay(this::checkHeldButtons, HELD_CHECK_MS, HELD_CHECK_MS,
                TimeUnit.MILLISECONDS);
        if (App.getInputSimulator() != null) {
            // the active layout is watched while a client is connected
            App.getInputSimulator().clientConnected();
        }
        App.notifyConnection(this.mCmdConn);
    }

    /** The characters this server can type, with the generation of its keyboard map. */
    private synchronized void sendCharset() {
        // the list first: reading it detects the active layout, which may change the generation
        InputSimulator.Typable lTypable = App.getInputSimulator().getTypable();
        int lGeneration = App.getInputSimulator().getKeyboardMapGeneration();

        try {
            mCmdConn.write(new CharsetCommand(lGeneration, lTypable.imeMode, lTypable.codePoints, lTypable.keys));
            mSentGeneration = lGeneration;
            System.out.println("character list sent: " + lTypable.codePoints.length + " characters, IME "
                    + (lTypable.imeMode == CharsetCommand.IME_LATIN ? "latin mode"
                            : lTypable.imeMode == CharsetCommand.IME_NATIVE ? "native mode"
                            : lTypable.imeMode == CharsetCommand.IME_UNKNOWN ? "mode not known yet" : "none")
                    + ", keys of a q z w m: " + keysOf(lTypable, "aqzwm"));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * The evdev keys of a few letters, "-" if absent: they tell AZERTY (a on 16), QWERTY
     * (a on 30) and QWERTZ (z on 21) apart in the log. The map, not what is typed.
     */
    private static String keysOf(InputSimulator.Typable pTypable, String pLetters) {
        StringBuilder lOut = new StringBuilder();
        for (char lLetter : pLetters.toCharArray()) {
            int lIdx = java.util.Arrays.binarySearch(pTypable.codePoints, lLetter);
            lOut.append((lOut.length() == 0) ? "" : "/").append((lIdx < 0) ? "-" : String.valueOf(pTypable.keys[lIdx]));
        }
        return lOut.toString();
    }

    /**
     * Answer to a keystroke, only when there is something to say: the keyboard map changed
     * since the last list this client asked for (another layout).
     * The server never speaks first: the client has just typed or clicked -- right away, or
     * at the layout recheck a moment later -- so it is listening.
     */
    private synchronized void answerKeystroke() {
        int lGeneration;

        if ((mProtocol < 3) || (mSentGeneration < 0)) {
            return;
        }
        lGeneration = App.getInputSimulator().getKeyboardMapGeneration();
        if ((lGeneration == mSentGeneration) || (lGeneration == mAnnouncedGeneration)) {
            return;
        }
        try {
            mCmdConn.write(new KeyboardStatusCommand(KeyboardStatusCommand.CODE_TABLE_CHANGED, 0));
            mAnnouncedGeneration = lGeneration;
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Reads the layout again after RECHECK_DELAYS_MS, and tells the client if it changed. */
    private void scheduleRecheck() {
        if (mProtocol < 3) {
            return;
        }
        for (long lDelay : RECHECK_DELAYS_MS) {
            sRecheck.schedule(() -> {
                if (mIsStarted) {
                    App.getInputSimulator().refreshLayout();
                    answerKeystroke();
                }
            }, lDelay, TimeUnit.MILLISECONDS);
        }
    }

    /** The platform as the protocol names it. */
    public static byte platformOf(OsFamily pOsFamily) {
        switch (pOsFamily) {
            case WINDOWS:
                return AuthenticationCommandResponse.PLATFORM_WINDOWS;
            case MACINTOSH:
                return AuthenticationCommandResponse.PLATFORM_MACINTOSH;
            case LINUX:
                return AuthenticationCommandResponse.PLATFORM_LINUX;
            default:
                return AuthenticationCommandResponse.PLATFORM_OTHER;
        }
    }

    /** The protocol negotiated at authentication, 0 before. */
    public int getProtocol() {
        return mProtocol;
    }
    
    /** The phone's key, as seen in the TLS session. */
    public String getPhoneFingerprint() {
        return mPhoneFingerprint;
    }

    public long getOrder() {
        return mOrder;
    }

    public void close() {
        if (!mIsStarted) {
            return;
        }
        mClosing = true;
        // here too, not only when the reading thread ends: the server may be quitting. First:
        // closing may take a while when the phone no longer answers
        releaseButtons();
        try {
            mCmdConn.close();
        } catch (Exception e) {
            //noop
        }
    }

    /**
     * The phone holds a mouse button and says nothing any more (Wi-Fi lost, battery empty): the
     * connection counts as lost, and all goes back to normal.
     */
    private void checkHeldButtons() {
        if (mIsStarted && !mClosing && mHeldButtons.isAbandoned()) {
            System.out.println("the phone is silent with a mouse button held: its session ends");
            // on a thread of its own: this one is shared by all the sessions
            new Thread(this::close, "silent-session-close").start();
        }
    }

    private void releaseButtons() {
        if (App.getInputSimulator() == null) {
            return;
        }
        for (MouseButtonCommand lRelease : mHeldButtons.releases()) {
            System.out.println("session ended with a mouse button held: released");
            App.getInputSimulator().mouseButton(lRelease);
        }
    }
    
    public boolean isStarted() {
        return mIsStarted;
    }
    
    public void writeCommand(BaseCommand command) throws IOException {
        if (!mIsStarted) {
            throw new IllegalStateException("Not Started");
        }
        mCmdConn.write(command);
    }
}
