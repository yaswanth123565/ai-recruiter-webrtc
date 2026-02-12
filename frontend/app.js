const localVideo = document.getElementById("localVideo");
const remoteVideos = document.getElementById("remoteVideos");
const myIdSpan = document.getElementById("myId");

let socket;
let myId;
let localStream;
const peers = {};

const iceConfig = {
  iceServers: [{ urls: "stun:stun.l.google.com:19302" }]
};

async function startLocalVideo() {
  localStream = await navigator.mediaDevices.getUserMedia({ video: true, audio: true });
  localVideo.srcObject = localStream;
}

function createPeer(peerId) {
  if (peers[peerId]) return peers[peerId];

  const pc = new RTCPeerConnection(iceConfig);

  localStream.getTracks().forEach(t => pc.addTrack(t, localStream));

  const video = document.createElement("video");
  video.autoplay = true;
  video.playsInline = true;
  video.width = 240;
  remoteVideos.appendChild(video);

  pc.ontrack = e => video.srcObject = e.streams[0];

  pc.onicecandidate = e => {
    if (e.candidate) {
      socket.send(JSON.stringify({
        type: "candidate",
        from: myId,
        to: peerId,
        payload: e.candidate
      }));
    }
  };

  peers[peerId] = { pc, video };
  return peers[peerId];
}

async function createOffer(peerId) {
  const { pc } = createPeer(peerId);
  const offer = await pc.createOffer();
  await pc.setLocalDescription(offer);

  socket.send(JSON.stringify({
    type: "offer",
    from: myId,
    to: peerId,
    payload: offer
  }));
}

async function handleOffer(msg) {
  const { pc } = createPeer(msg.from);
  await pc.setRemoteDescription(msg.payload);

  const answer = await pc.createAnswer();
  await pc.setLocalDescription(answer);

  socket.send(JSON.stringify({
    type: "answer",
    from: myId,
    to: msg.from,
    payload: answer
  }));
}

async function handleAnswer(msg) {
  await peers[msg.from].pc.setRemoteDescription(msg.payload);
}

async function handleCandidate(msg) {
  await peers[msg.from].pc.addIceCandidate(msg.payload);
}

(async () => {
  await startLocalVideo();

  socket = new WebSocket("wss://ai-recruiter-backend-anov.onrender.com/signal");


  socket.onmessage = async e => {
    const msg = JSON.parse(e.data);

    if (msg.type === "id") {
      myId = msg.payload;
      myIdSpan.innerText = myId;
      socket.send(JSON.stringify({ type: "join", room: "room1" }));
      return;
    }

    if (msg.type === "existing-user") {
      createPeer(msg.payload);
      return;
    }

    if (msg.type === "new-user") {
      await createOffer(msg.payload);
      return;
    }

    if (msg.type === "offer") await handleOffer(msg);
    if (msg.type === "answer") await handleAnswer(msg);
    if (msg.type === "candidate") await handleCandidate(msg);

    if (msg.type === "user-left") {
      const p = peers[msg.payload];
      if (p) {
        p.video.remove();
        p.pc.close();
        delete peers[msg.payload];
      }
    }
  };
})();