package boolgasoft.driss.server;

import boolgasoft.driss.pairing.ServerSecurity;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;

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
                while (true) {
                    
                    //"accept" method blocks until a connection is made
                    Socket lSocket = mServerSocket.accept();

                    // sorted on a thread of its own: a silent connection, or a slow TLS
                    // handshake, does not hold the next ones
                    new Thread(() -> admit(lSocket), "connection").start();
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
    
    /** The connection sorted, then its session started (TLS), or answered and closed. */
    private void admit(Socket pSocket) {
        ConnectionGate.Admitted lAdmitted = mGate.admit(pSocket);
        if (lAdmitted == null) {
            return;
        }
        ServerSession lSrvSess = new ServerSession(lAdmitted.getConnection(), mSecurity,
                lAdmitted.getPhoneFingerprint());
        // each client has its own session, on its own thread
        lSrvSess.startAsync();
        synchronized (mSessionList) {
            cleanDeadSessions();
            if (mIsClosing) {
                lSrvSess.close();
            } else {
                mSessionList.add(lSrvSess);
            }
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
