package boolgasoft.driss.server;

import boolgasoft.driss.pairing.ServerSecurity;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

public class ServerConnection {

    private final int mListeningPort;
    /** The server's key and the phones it accepts. */
    private final ServerSecurity mSecurity;
    /** Sorts what comes in: TLS, an app from before TLS, anything else. */
    private final ConnectionGate mGate;
    private ServerSocket mServerSocket;
    /** Read by the accept thread too. */
    private volatile boolean mIsClosing;
    private boolean mIsStarted;
    private final ArrayList<ServerSession> mSessionList;

    public ServerConnection(int pListeningPort, ServerSecurity pSecurity, byte pPlatform) {
        super();

        mListeningPort = pListeningPort;
        mSecurity = pSecurity;
        mGate = new ConnectionGate(pSecurity, pPlatform);
        mIsClosing = false;
        mIsStarted = false;
        mSessionList = new ArrayList<>();
    }
    
    public int getListeningPort() {
        return mListeningPort;
    }

    public ServerSecurity getSecurity() {
        return mSecurity;
    }

    /** The port really opened: the one asked for, or the one the system chose for 0 (tests). */
    public int getLocalPort() {
        return mServerSocket.getLocalPort();
    }

    /** False when the port could not be opened (or the server has stopped). */
    public boolean isListening() {
        return mServerSocket != null && !mServerSocket.isClosed();
    }

    public void startAsync() throws IOException {
        if (mIsStarted) {
            throw new IllegalStateException("Already Started");
        }
        mIsStarted = true;
        
        mServerSocket = new ServerSocket(mListeningPort);
        
        new Thread(()  -> {
            try {
                for (long lCount = 0; ; lCount++) {
                    
                    //"accept" method blocks until a connection is made
                    Socket lSocket = mServerSocket.accept();

                    // sorted on a thread of its own: a silent connection, or a slow TLS
                    // handshake, does not hold the next ones
                    long lOrder = lCount;
                    new Thread(() -> admit(lSocket, lOrder), "connection").start();
                }
            } catch (IOException e) {
                if (!mIsClosing) {
                    this.close();
                    e.printStackTrace();
                }
            } finally {
                mIsClosing = false;
            }
        }).start();
    }
    
    /**
     * The connection sorted, then its session started (TLS), or answered and closed. pOrder: its
     * rank among the connections accepted.
     */
    private void admit(Socket pSocket, long pOrder) {
        ConnectionGate.Admitted lAdmitted = mGate.admit(pSocket);
        if (lAdmitted == null) {
            return;
        }
        ServerSession lSrvSess = new ServerSession(lAdmitted.getConnection(), mSecurity,
                lAdmitted.getPhoneFingerprint(), pOrder);
        // each client has its own session, on its own thread
        lSrvSess.startAsync();
        List<ServerSession> lLeftBehind = new ArrayList<>();
        synchronized (mSessionList) {
            cleanDeadSessions();
            // The app keeps one connection at a time: this phone (its key, proved by the
            // handshake) left the earlier ones without closing them (Wi-Fi lost, app killed),
            // and nothing else would end them. Earlier by rank: a slow handshake may end after
            // the next connection's.
            for (ServerSession lSession : mSessionList) {
                if (lSession.getOrder() < pOrder
                        && lSession.getPhoneFingerprint().equals(lSrvSess.getPhoneFingerprint())) {
                    lLeftBehind.add(lSession);
                }
            }
            if (mIsClosing) {
                lSrvSess.close();
            } else {
                mSessionList.add(lSrvSess);
            }
        }
        for (ServerSession lSession : lLeftBehind) {
            System.out.println("the phone is back: its previous session, never closed, ends");
            lSession.close();
        }
    }

    private void cleanDeadSessions() {
        boolean lFound;
        ServerSession lSession;
        
        synchronized (mSessionList) {
            lFound = true;
            while (lFound) {
                lFound = false;
                for (int i = 0; i < mSessionList.size(); i++) {
                    lSession = mSessionList.get(i);
                    if (!lSession.isStarted()) {
                        lSession.close();
                        mSessionList.remove(i);
                        lFound = true;
                        break;
                    }
                }
            }
        }
    }
    
    /** Ends the sessions of the phone whose key is pFingerprint: it was removed from the list. */
    public void disconnect(String pFingerprint) {
        synchronized (mSessionList) {
            for (ServerSession lSession : mSessionList) {
                if (pFingerprint.equals(lSession.getPhoneFingerprint())) {
                    lSession.close();
                }
            }
        }
    }

    public void close() {
        if (!mIsStarted) {
            return;
        }
        if (mIsClosing) {
            return;
        }
        mIsClosing = true;

        // null when the port could not be opened: started, but never listening
        if (mServerSocket != null) {
            try {
                mServerSocket.close();
            } catch (IOException e) {
                if (!mServerSocket.isClosed()) {
                    e.printStackTrace();
                }
            }
        }
        
        synchronized (mSessionList) {
            for (int i = 0; i < mSessionList.size(); i++) {
                mSessionList.get(i).close();
            }
        }
    }
    
    

}
