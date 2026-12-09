'use client';

import {useEffect,useRef,useState} from 'react';
import {Room,RoomEvent,Track,VideoPresets,RemoteTrack,RemoteTrackPublication} from 'livekit-client';
import {apiFetch} from '@/lib/api';

export default function SharedNativeMedia({sessionId,teacher,low,rear=true,screen=false,onConnected}:{
 sessionId:string;teacher:boolean;low:boolean;rear?:boolean;screen?:boolean;onConnected?:()=>void
}){
 const mount=useRef<HTMLDivElement>(null);
 const notify=useRef(onConnected);notify.current=onConnected;
 const [status,setStatus]=useState('جارٍ الاتصال بمحرك البث الموحد…');
 const [error,setError]=useState('');
 const [audioBlocked,setAudioBlocked]=useState(false);
 const activeRoom=useRef<Room|null>(null);
 useEffect(()=>{
  let active=true;
  const room=new Room({adaptiveStream:true,dynacast:true});
  activeRoom.current=room;
  const attach=(track:RemoteTrack)=>{if(!active||!mount.current)return;if(low&&!teacher&&track.kind===Track.Kind.Video)return;const element=track.attach();element.className='w-full h-full object-contain';mount.current.appendChild(element);};
  const subscribe=(pub:RemoteTrackPublication)=>{if(!low||teacher||pub.kind===Track.Kind.Audio)pub.setSubscribed(true);};
  room.on(RoomEvent.TrackPublished,subscribe).on(RoomEvent.TrackSubscribed,attach)
   .on(RoomEvent.TrackUnsubscribed,track=>track.detach().forEach(e=>e.remove()))
   .on(RoomEvent.LocalTrackPublished,pub=>{if(active&&teacher&&pub.track?.kind===Track.Kind.Video&&mount.current){const e=pub.track.attach();e.className='w-full h-full object-contain';mount.current.appendChild(e);}})
   .on(RoomEvent.LocalTrackUnpublished,pub=>pub.track?.detach().forEach(e=>e.remove()))
   .on(RoomEvent.AudioPlaybackStatusChanged,()=>{if(active)setAudioBlocked(!room.canPlaybackAudio);})
   .on(RoomEvent.Reconnecting,()=>{if(active)setStatus('جارٍ إعادة الاتصال…');})
   .on(RoomEvent.Reconnected,()=>{if(active)setStatus('أعيد الاتصال');})
   .on(RoomEvent.Disconnected,()=>{if(active)setStatus('انقطع الاتصال بالوسائط');});
  async function connect(){
   try{
    const grant=await apiFetch<{server_url:string;participant_token:string}>('/live-sessions/'+encodeURIComponent(sessionId)+'/native-media',{method:'POST'});
    const endpoint=new URL(grant.server_url);
    if(endpoint.protocol!=='wss:'||endpoint.username||endpoint.password||endpoint.search||endpoint.hash||typeof grant.participant_token!=='string')throw new Error('عنوان وسائط غير معتمد');
    if(!active)return;
    await room.connect(grant.server_url,grant.participant_token,{autoSubscribe:!low||teacher});
    if(!active){await room.disconnect();return;}
    for(const p of Array.from(room.remoteParticipants.values()))for(const pub of Array.from(p.trackPublications.values())){subscribe(pub);if(pub.track&&!low)attach(pub.track);}
    if(teacher){
     await room.localParticipant.setMicrophoneEnabled(true);
     if(screen)await room.localParticipant.setScreenShareEnabled(true);
     else await room.localParticipant.setCameraEnabled(true,{facingMode:rear?'environment':'user',resolution:low?VideoPresets.h360.resolution:VideoPresets.h720.resolution});
    }
    if(!active){await room.disconnect();return;}
    setStatus(teacher?'الاستوديو متصل — تحقق من استقبال طالب آخر':'متصل بالقاعة الموحدة');
    notify.current?.();
   }catch(_){if(active){setError('تعذر تشغيل محرك البث الموحد. تحقق من إعداد الخادم وصلاحية الحصة والأذونات.');setStatus('لم يثبت الاتصال');}await room.disconnect();}
  }
  void connect();
  return ()=>{active=false;activeRoom.current=null;void room.disconnect();};
 },[sessionId,teacher,low,rear,screen]);
 return <div className="relative h-full w-full flex flex-col bg-black text-white"><p role="status" className="p-2 text-sm">{status}</p>{error&&<p role="alert" className="p-2 text-red-200">{error}</p>}{audioBlocked&&<button type="button" onClick={()=>void activeRoom.current?.startAudio()} className="p-2 bg-slate-700">تشغيل الصوت</button>}<div ref={mount} className="flex-1 min-h-0 flex items-center justify-center overflow-hidden"/></div>;
}
